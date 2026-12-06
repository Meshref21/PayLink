package com.paylink.payment;

import java.util.UUID;

public class IllegalPaymentTransitionException extends RuntimeException {
    public IllegalPaymentTransitionException(UUID paymentId, String state, String action) {
        super("Illegal payment transition: payment=" + paymentId
                + ", state=" + state + ", action=" + action);
    }
}
