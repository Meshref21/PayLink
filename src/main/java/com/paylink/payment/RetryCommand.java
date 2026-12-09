package com.paylink.payment;

import com.paylink.ConfigService;
import com.paylink.account.Agent;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.HoldRepository;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One re-query attempt for an Unknown payment (Command pattern). It only asks the biller for
 * the payment's STATUS; it never sends the payment again, so it cannot double charge.
 * Safe to run twice: the state is re-checked under a row lock before anything changes.
 */
public class RetryCommand {

    public enum Outcome { CONFIRMED, REFUSED, NO_ANSWER, SKIPPED }

    private record Target(String reference, BillerAdapter adapter) {}

    private final UUID paymentId;
    private final int attempt;
    private final PaymentRepository payments;
    private final PaymentStatusTransitionRepository transitions;
    private final BillerAdapterFactory adapterFactory;
    private final AuditRecorder auditRecorder;
    private final WalletService walletService;
    private final HoldRepository holdRepository;
    private final ConfigService configService;
    private final TransactionTemplate txTemplate;

    public RetryCommand(
            UUID paymentId,
            int attempt,
            PaymentRepository payments,
            PaymentStatusTransitionRepository transitions,
            BillerAdapterFactory adapterFactory,
            AuditRecorder auditRecorder,
            TransactionTemplate txTemplate) {
        this(paymentId, attempt, payments, transitions, adapterFactory, auditRecorder,
                null, null, null, txTemplate);
    }

    public RetryCommand(
            UUID paymentId,
            int attempt,
            PaymentRepository payments,
            PaymentStatusTransitionRepository transitions,
            BillerAdapterFactory adapterFactory,
            AuditRecorder auditRecorder,
            WalletService walletService,
            HoldRepository holdRepository,
            ConfigService configService,
            TransactionTemplate txTemplate) {
        this.paymentId = paymentId;
        this.attempt = attempt;
        this.payments = payments;
        this.transitions = transitions;
        this.adapterFactory = adapterFactory;
        this.auditRecorder = auditRecorder;
        this.walletService = walletService;
        this.holdRepository = holdRepository;
        this.configService = configService;
        this.txTemplate = txTemplate;
    }

    public UUID paymentId() {
        return paymentId;
    }

    public int attempt() {
        return attempt;
    }

    public Outcome execute() {
        // 1. Is it still Unknown? Read what we need, but keep no lock during the biller call.
        Target target = txTemplate.execute(status -> payments.findById(paymentId)
                .filter(p -> p.getStatus() == PaymentStatus.UNKNOWN && p.getBiller() != null)
                .map(p -> new Target(p.getReferenceCode(), adapterFactory.getAdapter(p.getBiller())))
                .orElse(null));
        if (target == null) {
            return Outcome.SKIPPED;
        }

        // 2. Ask for the STATUS only (never adapter.pay).
        BillerResponse answer = target.adapter().queryStatus(target.reference());
        Outcome outcome = classify(answer);
        if (outcome == Outcome.NO_ANSWER) {
            return outcome;
        }

        // 3. A callback or settlement result may have won the race: re-check under a lock.
        return txTemplate.execute(status -> apply(outcome, answer));
    }

    private Outcome apply(Outcome outcome, BillerResponse answer) {
        Payment payment = payments.findByIdForUpdate(paymentId).orElse(null);
        if (payment == null || payment.getStatus() != PaymentStatus.UNKNOWN) {
            return Outcome.SKIPPED;
        }

        String reason;
        if (outcome == Outcome.CONFIRMED) {
            reason = "Biller confirmed on re-query " + attempt + ": "
                    + answer.billerTransactionId();
            payment.complete();
            transitions.save(new PaymentStatusTransition(
                    payment, PaymentStatus.UNKNOWN, PaymentStatus.COMPLETED, reason));
            payments.saveAndFlush(payment);

            if (walletService != null && holdRepository != null) {
                UUID holdId = holdRepository.findByPaymentId(paymentId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Hold for retried payment " + paymentId + " not found"))
                        .getId();
                walletService.convertHold(holdId);

                if (payment.getFeeAmount() != null) {
                    Money fee = payment.getFeeAmountMoney();
                    if (fee.isPositive()) {
                        walletService.recordFeeIncome(
                                payment.getId(), fee,
                                "Service fee for retried payment " + payment.getReferenceCode());
                        if (payment.getAgent() != null) {
                            Money commission = fee.multiply(resolveAgentCommissionRate(payment));
                            if (commission.isPositive()) {
                                walletService.creditCommission(
                                        payment.getWallet().getId(), payment.getId(), commission,
                                        "Agent commission for retried payment "
                                                + payment.getReferenceCode());
                            }
                        }
                    }
                }
            }
        } else {
            reason = "Biller refused on re-query " + attempt + ": " + answer.message();
            payment.fail();
            transitions.save(new PaymentStatusTransition(
                    payment, PaymentStatus.UNKNOWN, PaymentStatus.FAILED, reason));
            payments.saveAndFlush(payment);

            if (walletService != null && holdRepository != null) {
                UUID holdId = holdRepository.findByPaymentId(paymentId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Hold for retried payment " + paymentId + " not found"))
                        .getId();
                walletService.releaseHold(holdId);

                payment.refund();
                transitions.save(new PaymentStatusTransition(
                        payment, PaymentStatus.FAILED, PaymentStatus.REFUNDED,
                        "Hold released after refused retry; funds refunded"));
                payments.saveAndFlush(payment);
            }
        }
        auditRecorder.record("SYSTEM", "PAYMENT_RETRY_" + outcome, reason,
                "PAYMENT", payment.getReferenceCode());
        return outcome;
    }

    private BigDecimal resolveAgentCommissionRate(Payment payment) {
        try {
            if (configService != null) {
                return configService.getDecimal("commission.agent.percentage");
            }
        } catch (RuntimeException ignored) {
            // Fall back to the Agent entity or the default 40% rate.
        }
        if (payment.getAgent() instanceof Agent agent
                && agent.getCommissionRate() != null) {
            return agent.getCommissionRate();
        }
        return new BigDecimal("0.40");
    }

    private static Outcome classify(BillerResponse answer) {
        if (answer == null || answer.timedOut()) {
            return Outcome.NO_ANSWER;
        }
        String status = answer.status();
        if ("CONFIRMED".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)) {
            return Outcome.CONFIRMED;
        }
        if ("REFUSED".equalsIgnoreCase(status) || "FAILED".equalsIgnoreCase(status)) {
            return Outcome.REFUSED;
        }
        return Outcome.NO_ANSWER; // UNAVAILABLE, TIMED_OUT, PENDING, ...
    }
}