package com.paylink.payment;

import io.swagger.v3.oas.annotations.media.Schema;

/** Lifecycle states of a PayLink bill payment. */
@Schema(
    description =
        "Payment lifecycle state: INITIATED (Initiated), FUNDS_HELD (FundsHeld), "
            + "SENT_TO_BILLER (SentToBiller), COMPLETED (Completed), FAILED (Failed), "
            + "UNKNOWN (Unknown - timed out, being processed), REJECTED (Rejected by fraud/limits), "
            + "REFUNDED (Refunded to wallet)")
public enum PaymentStatus {
    INITIATED,
    FUNDS_HELD,
    SENT_TO_BILLER,
    COMPLETED,
    FAILED,
    UNKNOWN,
    REJECTED,
    REFUNDED;

    private static final PaymentState INITIATED_STATE = new Initiated();
    private static final PaymentState FUNDS_HELD_STATE = new FundsHeld();
    private static final PaymentState SENT_TO_BILLER_STATE = new SentToBiller();
    private static final PaymentState COMPLETED_STATE = new Completed();
    private static final PaymentState FAILED_STATE = new Failed();
    private static final PaymentState UNKNOWN_STATE = new Unknown();
    private static final PaymentState REJECTED_STATE = new Rejected();
    private static final PaymentState REFUNDED_STATE = new Refunded();

    PaymentState toState() {
        return switch (this) {
            case INITIATED -> INITIATED_STATE;
            case FUNDS_HELD -> FUNDS_HELD_STATE;
            case SENT_TO_BILLER -> SENT_TO_BILLER_STATE;
            case COMPLETED -> COMPLETED_STATE;
            case FAILED -> FAILED_STATE;
            case UNKNOWN -> UNKNOWN_STATE;
            case REJECTED -> REJECTED_STATE;
            case REFUNDED -> REFUNDED_STATE;
        };
    }
}
