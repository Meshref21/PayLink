package com.paylink.payment;

import com.paylink.ConfigService;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.exceptions.PaymentNotFoundException;
import com.paylink.wallet.WalletService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Schedules and dispatches {@link RetryCommand} attempts for {@link PaymentStatus#UNKNOWN}
 * payments using persisted {@code next_retry_at} timestamps and a {@code @Scheduled} poll so
 * schedules survive application restarts (FR-13).
 */
@Service
public class RetryScheduler {

  private static final Logger LOGGER = LoggerFactory.getLogger(RetryScheduler.class);
  private static final String DELAYS_KEY = "retry.unknown.delays_minutes";
  private static final String MAX_ATTEMPTS_KEY = "retry.unknown.max_attempts";

  private final PaymentRepository payments;
  private final PaymentStatusTransitionRepository transitions;
  private final BillerAdapterFactory adapterFactory;
  private final WalletService walletService;
  private final ConfigService configService;
  private final AuditRecorder auditRecorder;
  private final TransactionTemplate txTemplate;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  /** Creates a retry scheduler driven by persisted retry times and {@link Clock}. */
  public RetryScheduler(
      PaymentRepository payments,
      PaymentStatusTransitionRepository transitions,
      BillerAdapterFactory adapterFactory,
      WalletService walletService,
      ConfigService configService,
      AuditRecorder auditRecorder,
      TransactionTemplate txTemplate,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.payments = Objects.requireNonNull(payments, "payments must not be null");
    this.transitions = Objects.requireNonNull(transitions, "transitions must not be null");
    this.adapterFactory = Objects.requireNonNull(adapterFactory, "adapterFactory must not be null");
    this.walletService = Objects.requireNonNull(walletService, "walletService must not be null");
    this.configService = Objects.requireNonNull(configService, "configService must not be null");
    this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    this.txTemplate = Objects.requireNonNull(txTemplate, "txTemplate must not be null");
    this.eventPublisher = eventPublisher;
    this.clock = Objects.requireNonNull(clock, "clock must not be null");
  }

  /**
   * Plans the next retry attempt for {@code paymentId} using {@code retry.unknown.delays_minutes}
   * and {@code retry.unknown.max_attempts}. Returns the scheduled {@code nextRetryAt} instant, or
   * {@code null} if the payment is no longer {@code UNKNOWN} or all attempts are exhausted.
   */
  public Instant schedulePayment(UUID paymentId) {
    Objects.requireNonNull(paymentId, "paymentId must not be null");
    return txTemplate.execute(
        status -> {
          Payment payment =
              payments
                  .findByIdForUpdate(paymentId)
                  .or(() -> payments.findById(paymentId))
                  .orElseThrow(
                      () -> new PaymentNotFoundException("Payment not found: " + paymentId));

          if (payment.getStatus() != PaymentStatus.UNKNOWN) {
            if (payment.getNextRetryAt() != null) {
              payment.setNextRetryAt(null);
              payments.saveAndFlush(payment);
            }
            return null;
          }

          int nextAttempt = payment.getRetryAttempt() + 1;
          int maxAttempts = configService.getInt(MAX_ATTEMPTS_KEY);
          if (nextAttempt > maxAttempts) {
            if (payment.getNextRetryAt() != null) {
              payment.setNextRetryAt(null);
              payments.saveAndFlush(payment);
            }
            return null;
          }

          List<Long> delaysMinutes = parseDelaysMinutes();
          if (nextAttempt > delaysMinutes.size()) {
            throw new IllegalStateException(
                "Configuration key "
                    + DELAYS_KEY
                    + " must contain at least "
                    + nextAttempt
                    + " delay values");
          }

          long delayMinutes = delaysMinutes.get(nextAttempt - 1);
          Instant nextRetryAt = clock.instant().plus(Duration.ofMinutes(delayMinutes));
          payment.setNextRetryAt(nextRetryAt);
          payments.saveAndFlush(payment);
          return nextRetryAt;
        });
  }

  /** Polls for due {@code UNKNOWN} payments and executes one {@link RetryCommand} per payment. */
  @Scheduled(fixedDelayString = "${paylink.retry.poll-delay-ms:10000}")
  public void processDueRetries() {
    List<Payment> duePayments =
        payments.findByStatusAndNextRetryAtLessThanEqual(PaymentStatus.UNKNOWN, clock.instant());
    for (Payment duePayment : duePayments) {
      try {
        int attemptNumber = duePayment.getRetryAttempt() + 1;
        int maxAttempts = configService.getInt(MAX_ATTEMPTS_KEY);
        if (attemptNumber > maxAttempts) {
          schedulePayment(duePayment.getId());
          continue;
        }
        RetryCommand command = newCommand(duePayment.getId(), attemptNumber);
        RetryCommand.Outcome outcome = command.execute();
        if (outcome == RetryCommand.Outcome.NO_ANSWER) {
          schedulePayment(duePayment.getId());
        }
      } catch (RuntimeException exception) {
        LOGGER.error("Retry execution failed for payment {}", duePayment.getId(), exception);
      }
    }
  }

  /** Creates a {@link RetryCommand} for the given payment and 1-based attempt number. */
  public RetryCommand newCommand(UUID paymentId, int attemptNumber) {
    return new RetryCommand(
        paymentId,
        attemptNumber,
        payments,
        transitions,
        adapterFactory,
        walletService,
        configService,
        auditRecorder,
        txTemplate,
        eventPublisher);
  }

  private List<Long> parseDelaysMinutes() {
    String raw = configService.get(DELAYS_KEY);
    String[] parts = raw.split(",");
    List<Long> delays = new ArrayList<>(parts.length);
    for (String part : parts) {
      String trimmed = part.trim();
      if (trimmed.isEmpty()) {
        continue;
      }
      long minutes;
      try {
        minutes = Long.parseLong(trimmed);
      } catch (NumberFormatException exception) {
        throw new IllegalStateException(
            "Configuration key " + DELAYS_KEY + " must contain integers, got: " + raw, exception);
      }
      if (minutes < 0) {
        throw new IllegalStateException(
            "Configuration key " + DELAYS_KEY + " delays must be non-negative, got: " + raw);
      }
      delays.add(minutes);
    }
    if (delays.isEmpty()) {
      throw new IllegalStateException(
          "Configuration key " + DELAYS_KEY + " must not be empty");
    }
    return delays;
  }
}
