package com.paylink.payment;

import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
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
    private final TransactionTemplate txTemplate;

    public RetryCommand(
            UUID paymentId,
            int attempt,
            PaymentRepository payments,
            PaymentStatusTransitionRepository transitions,
            BillerAdapterFactory adapterFactory,
            AuditRecorder auditRecorder,
            TransactionTemplate txTemplate) {
        this.paymentId = paymentId;
        this.attempt = attempt;
        this.payments = payments;
        this.transitions = transitions;
        this.adapterFactory = adapterFactory;
        this.auditRecorder = auditRecorder;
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

        PaymentStatus to;
        String reason;
        if (outcome == Outcome.CONFIRMED) {
            payment.complete();
            to = PaymentStatus.COMPLETED;
            reason = "Biller confirmed on re-query " + attempt + ": " + answer.billerTransactionId();
        } else {
            payment.fail();
            to = PaymentStatus.FAILED;
            reason = "Biller refused on re-query " + attempt + ": " + answer.message();
        }
        transitions.save(new PaymentStatusTransition(payment, PaymentStatus.UNKNOWN, to, reason));
        payments.saveAndFlush(payment);
        auditRecorder.record("SYSTEM", "PAYMENT_RETRY_" + outcome, reason,
                "PAYMENT", payment.getReferenceCode());
        return outcome;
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