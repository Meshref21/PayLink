package com.paylink.biller;

/** Normalized result returned by a biller adapter. */
public record BillerResponse(
        String reference,
        String billerTransactionId,
        String status,
        String message,
        boolean timedOut) {
}
