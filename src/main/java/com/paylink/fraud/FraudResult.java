package com.paylink.fraud;

public record FraudResult(boolean passed, String reason) {

    public static FraudResult pass() {
        return new FraudResult(true, null);
    }

    public static FraudResult reject(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("rejection reason must not be blank");
        }
        return new FraudResult(false, reason);
    }
}