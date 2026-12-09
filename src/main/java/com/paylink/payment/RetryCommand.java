package com.paylink.payment;

import com.paylink.ConfigService;
import com.paylink.account.Agent;
import com.paylink.account.User;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.exceptions.PaymentNotFoundException;
import com.paylink.shared.money.Money;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Command encapsulating one status re-query attempt for a payment in {@link PaymentStatus#UNKNOWN}
 * (FR-13). Uses {@code queryStatus} only — never {@code pay} — and re-checks state under a row
 * lock so concurrent callbacks or duplicate executions remain idempotent.
 */
public class RetryCommand {

  /** Result of executing a single retry re-query attempt. */
  public enum Outcome {
    CONFIRMED,
    REFUSED,
    NO_ANSWER,
    SKIPPED
  }

  private static final BigDecimal DEFAULT_AGENT_COMMISSION_RATE = new BigDecimal("0.40");

  private final UUID paymentId;
  private final int attemptNumber;
  private final PaymentRepository payments;
  private final PaymentStatusTransitionRepository transitions;
  private final BillerAdapterFactory adapterFactory;
  private final WalletService walletService;
  private final ConfigService configService;
  private final AuditRecorder auditRecorder;
  private final TransactionTemplate txTemplate;
  private final ApplicationEventPublisher eventPublisher;

  /** Creates a retry command for {@code paymentId} and 1-based {@code attemptNumber}. */
  public RetryCommand(
      UUID paymentId,
      int attemptNumber,
      PaymentRepository payments,
      PaymentStatusTransitionRepository transitions,
      BillerAdapterFactory adapterFactory,
      WalletService walletService,
      ConfigService configService,
      AuditRecorder auditRecorder,
      TransactionTemplate txTemplate,
      ApplicationEventPublisher eventPublisher) {
    this.paymentId = Objects.requireNonNull(paymentId, "paymentId must not be null");
    if (attemptNumber < 1) {
      throw new IllegalArgumentException("attemptNumber must be >= 1, got " + attemptNumber);
    }
    this.attemptNumber = attemptNumber;
    this.payments = Objects.requireNonNull(payments, "payments must not be null");
    this.transitions = Objects.requireNonNull(transitions, "transitions must not be null");
    this.adapterFactory = Objects.requireNonNull(adapterFactory, "adapterFactory must not be null");
    this.walletService = Objects.requireNonNull(walletService, "walletService must not be null");
    this.configService = configService;
    this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    this.txTemplate = Objects.requireNonNull(txTemplate, "txTemplate must not be null");
    this.eventPublisher = eventPublisher;
  }

  public UUID getPaymentId() {
    return paymentId;
  }

  public int getAttemptNumber() {
    return attemptNumber;
  }

  /**
   * Executes this re-query attempt. Safe to run twice and safe under concurrent callback or
   * settlement transitions.
   */
  public Outcome execute() {
    PaymentSnapshot snapshot =
        txTemplate.execute(
            status -> {
              Payment payment =
                  payments
                      .findById(paymentId)
                      .orElseThrow(
                          () -> new PaymentNotFoundException("Payment not found: " + paymentId));
              if (payment.getStatus() != PaymentStatus.UNKNOWN) {
                return null;
              }
              Biller biller = payment.getBiller();
              if (biller != null) {
                // Initialize lazy proxy while the Hibernate session is open.
                biller.getCode();
              }
              return new PaymentSnapshot(payment.getReferenceCode(), biller);
            });

    if (snapshot == null) {
      return Outcome.SKIPPED;
    }
    if (snapshot.biller() == null) {
      return recordNoAnswer();
    }

    BillerResponse response =
        adapterFactory.getAdapter(snapshot.biller()).queryStatus(snapshot.referenceCode());
    if (isConfirmed(response)) {
      return applyConfirmed(response);
    }
    if (isRefused(response)) {
      return applyRefused(response);
    }
    return recordNoAnswer();
  }

  private Outcome applyConfirmed(BillerResponse response) {
    return txTemplate.execute(
        status -> {
          Payment managed = lockPayment();
          if (managed.getStatus() != PaymentStatus.UNKNOWN) {
            clearScheduleIfSet(managed);
            return Outcome.SKIPPED;
          }

          final String reason =
              response.billerTransactionId() != null && !response.billerTransactionId().isBlank()
                  ? "Retry attempt "
                      + attemptNumber
                      + " confirmed: "
                      + response.billerTransactionId()
                  : "Retry attempt " + attemptNumber + " confirmed";
          managed.complete();
          managed.setNextRetryAt(null);
          managed = payments.saveAndFlush(managed);
          transitions.save(
              new PaymentStatusTransition(
                  managed, PaymentStatus.UNKNOWN, PaymentStatus.COMPLETED, reason));

          UUID holdId = walletService.holdIdForPayment(managed.getId());
          walletService.convertHold(holdId);
          Money fee = managed.getFeeAmountMoney();
          walletService.recordFeeIncome(
              managed.getId(), fee, "Service fee for payment " + managed.getReferenceCode());

          if (managed.getAgent() != null && fee.isPositive()) {
            Money commission = fee.multiply(resolveCommissionRate(managed.getAgent()));
            if (commission.isPositive()) {
              walletService.creditCommission(
                  managed.getWallet().getId(),
                  managed.getId(),
                  commission,
                  "Agent commission for payment " + managed.getReferenceCode());
              auditRecorder.record(
                  "agent:" + managed.getAgent().getId(),
                  "COMMISSION_CREDITED",
                  "Credited " + commission + " commission for " + managed.getReferenceCode(),
                  "PAYMENT",
                  managed.getReferenceCode());
            }
          }

          auditRecorder.record(
              "SYSTEM",
              "PAYMENT_COMPLETED",
              "Retry confirmed "
                  + managed.getBiller().getCode()
                  + " "
                  + managed.getAmountMoney()
                  + " + fee "
                  + fee,
              "PAYMENT",
              managed.getReferenceCode());
          publishOutcome(managed, reason);
          return Outcome.CONFIRMED;
        });
  }

  private Outcome applyRefused(BillerResponse response) {
    return txTemplate.execute(
        status -> {
          Payment managed = lockPayment();
          if (managed.getStatus() != PaymentStatus.UNKNOWN) {
            clearScheduleIfSet(managed);
            return Outcome.SKIPPED;
          }

          final String reason =
              response.message() != null && !response.message().isBlank()
                  ? response.message()
                  : "Biller refused payment on retry attempt " + attemptNumber;
          managed.fail();
          managed.setNextRetryAt(null);
          managed = payments.saveAndFlush(managed);
          transitions.save(
              new PaymentStatusTransition(
                  managed, PaymentStatus.UNKNOWN, PaymentStatus.FAILED, reason));
          auditRecorder.record(
              "SYSTEM",
              "PAYMENT_FAILED",
              "Retry attempt "
                  + attemptNumber
                  + " failed for "
                  + managed.getBiller().getCode()
                  + ": "
                  + reason,
              "PAYMENT",
              managed.getReferenceCode());
          publishOutcome(managed, reason);
          return Outcome.REFUSED;
        });
  }

  private Outcome recordNoAnswer() {
    return txTemplate.execute(
        status -> {
          Payment managed = lockPayment();
          if (managed.getStatus() != PaymentStatus.UNKNOWN) {
            clearScheduleIfSet(managed);
            return Outcome.SKIPPED;
          }
          if (managed.getRetryAttempt() < attemptNumber) {
            managed.setRetryAttempt(attemptNumber);
            payments.saveAndFlush(managed);
          }
          return Outcome.NO_ANSWER;
        });
  }

  private Payment lockPayment() {
    return payments
        .findByIdForUpdate(paymentId)
        .or(() -> payments.findById(paymentId))
        .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + paymentId));
  }

  private void clearScheduleIfSet(Payment managed) {
    if (managed.getNextRetryAt() != null) {
      managed.setNextRetryAt(null);
      payments.saveAndFlush(managed);
    }
  }

  private BigDecimal resolveCommissionRate(User agentUser) {
    if (configService != null) {
      try {
        BigDecimal configured = configService.getDecimal("commission.agent.percentage");
        if (configured != null) {
          return configured;
        }
      } catch (RuntimeException ignored) {
        // Fall back to agent entity rate or default 40% if config key is absent in unit tests.
      }
    }
    if (agentUser instanceof Agent agent && agent.getCommissionRate() != null) {
      return agent.getCommissionRate();
    }
    return DEFAULT_AGENT_COMMISSION_RATE;
  }

  private void publishOutcome(Payment payment, String reason) {
    if (eventPublisher != null) {
      eventPublisher.publishEvent(
          new PaymentOutcomeEvent(
              payment.getId(),
              payment.getCustomer().getId(),
              payment.getCustomer().getPhoneNumber(),
              payment.getCustomer().getEmail(),
              payment.getReferenceCode(),
              payment.getBiller().getCode(),
              payment.getTotalAmount(),
              payment.getStatus(),
              reason));
    }
  }

  private static boolean isConfirmed(BillerResponse response) {
    return response != null
        && !response.timedOut()
        && ("CONFIRMED".equalsIgnoreCase(response.status())
            || "SUCCESS".equalsIgnoreCase(response.status()));
  }

  private static boolean isRefused(BillerResponse response) {
    return response != null
        && !response.timedOut()
        && ("REFUSED".equalsIgnoreCase(response.status())
            || "FAILED".equalsIgnoreCase(response.status())
            || "DECLINED".equalsIgnoreCase(response.status()));
  }

  private record PaymentSnapshot(String referenceCode, Biller biller) {}
}
