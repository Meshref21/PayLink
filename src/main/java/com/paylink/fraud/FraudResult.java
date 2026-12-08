package com.paylink.fraud;

/** Outcome of a fraud check: PASS, or REJECT with a human-readable reason. */
public record FraudResult(boolean passed, String reason) {

    private static final FraudResult PASS = new FraudResult(true, null);

    public static FraudResult pass() {
        return PASS;
    }

    public static FraudResult reject(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reject reason must not be blank");
        }
        return new FraudResult(false, reason);
    }
}