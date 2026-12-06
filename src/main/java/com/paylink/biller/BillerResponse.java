package com.paylink.biller;

import com.paylink.shared.money.Money;

/** Normalized result returned by a biller adapter. */
public record BillerResponse(
        String reference,
        String billerTransactionId,
        String status,
        String message,
        boolean timedOut,
        Money amountDue) {

    /** Convenience constructor when no inquiry amountDue applies. */
    public BillerResponse(
            String reference,
            String billerTransactionId,
            String status,
            String message,
            boolean timedOut) {
        this(reference, billerTransactionId, status, message, timedOut, null);
    }
}
