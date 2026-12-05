package com.paylink.biller;

import com.paylink.shared.money.Money;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Normalized request passed from payment processing to a biller adapter. */
public record BillerRequest(
        String reference,
        String billerCode,
        String serviceType,
        Money amount,
        Map<String, String> inputFields) {

    public BillerRequest {
        reference = requireText(reference, "reference");
        billerCode = requireText(billerCode, "billerCode").trim().toUpperCase(Locale.ROOT);
        serviceType = requireText(serviceType, "serviceType");
        Objects.requireNonNull(amount, "amount must not be null");
        inputFields = Map.copyOf(
                Objects.requireNonNull(inputFields, "inputFields must not be null"));
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be null or blank");
        }
        return value;
    }
}
