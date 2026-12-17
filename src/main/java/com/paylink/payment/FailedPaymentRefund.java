package com.paylink.payment;

import com.paylink.audit.AuditRecorder;
import com.paylink.wallet.WalletService;
import java.util.UUID;

/**
 * Single implementation of the failure-to-refund sequence (FR-13, FR-14, Hard Case #2/#3,
 * Wave 5 Task 3). A payment that the biller definitively refuses must end in terminal
 * {@code REFUNDED}: the hold is released back to the customer's available balance (no
 * money ever left the platform), the {@code FAILED -> REFUNDED} transition is recorded,
 * and a {@code PAYMENT_REFUNDED} audit row is written.
 *
 * <p>Callers must already hold the row lock on {@code payment} and must invoke this inside
 * the transaction that persists the result, so the hold release, the state change, the
 * transitions and the audit row commit or roll back together. The current state must be
 * able to fail ({@code SENT_TO_BILLER} or {@code UNKNOWN}); calling it twice is rejected
 * by the state machine ({@code Failed} cannot fail again), and
 * {@link WalletService#releaseHold(UUID)} itself ignores an already released hold.</p>
 */
final class FailedPaymentRefund {

    static final String RELEASED_REASON = "Hold released and funds refunded to wallet";

    private final WalletService walletService;
    private final PaymentStatusTransitionRepository transitions;
    private final AuditRecorder auditRecorder;
    private final PaymentStatusChangeRecorder statusChanges;

    FailedPaymentRefund(
            WalletService walletService,
            PaymentStatusTransitionRepository transitions,
            AuditRecorder auditRecorder) {
        this(walletService, transitions, auditRecorder, null);
    }

    FailedPaymentRefund(
            WalletService walletService,
            PaymentStatusTransitionRepository transitions,
            AuditRecorder auditRecorder,
            PaymentStatusChangeRecorder statusChanges) {
        this.walletService = walletService;
        this.transitions = transitions;
        this.auditRecorder = auditRecorder;
        this.statusChanges = statusChanges;
    }

    /**
     * Moves {@code payment} from {@code previousStatus} to {@code FAILED}, releases its
     * hold, moves it to terminal {@code REFUNDED}, and records the transitions and audit
     * row. Returns the same (now managed) payment instance.
     */
    Payment refund(
            Payment payment,
            PaymentStatus previousStatus,
            UUID holdId,
            String actorWho,
            String reason) {
        payment.fail();
        recordTransition(payment, previousStatus, PaymentStatus.FAILED, reason);

        walletService.releaseHold(holdId);

        payment.refund();
        if (statusChanges != null) {
            statusChanges.record(
                    payment,
                    PaymentStatus.FAILED,
                    PaymentStatus.REFUNDED,
                    RELEASED_REASON,
                    reason);
        } else {
            recordTransition(payment, PaymentStatus.FAILED, PaymentStatus.REFUNDED, RELEASED_REASON);
        }

        auditRecorder.record(
                actorWho,
                "PAYMENT_REFUNDED",
                "Payment " + payment.getReferenceCode() + " failed and refunded: " + reason,
                "PAYMENT",
                payment.getReferenceCode());
        return payment;
    }

    private void recordTransition(
            Payment payment, PaymentStatus from, PaymentStatus to, String reason) {
        if (statusChanges != null) {
            statusChanges.record(payment, from, to, reason);
        } else {
            transitions.save(new PaymentStatusTransition(payment, from, to, reason));
        }
    }
}
