package com.paylink.payment.dto;

import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response payload representing a payment and its lifecycle state (FR-9,
 * FR-11).
 */
public record PaymentResponse(
        UUID paymentId,
        String referenceCode,
        String billerCode,
        String serviceType,
        BigDecimal amount,
        BigDecimal fee,
        BigDecimal total,
        String currency,
        PaymentStatus state,
        Instant createdAt,
        String message) {

    /**
     * Backward-compatible constructor for callers that do not provide a status
     * message.
     */
    public PaymentResponse(
            UUID paymentId,
            String referenceCode,
            String billerCode,
            String serviceType,
            BigDecimal amount,
            BigDecimal fee,
            BigDecimal total,
            String currency,
            PaymentStatus state,
            Instant createdAt) {
        this(paymentId, referenceCode, billerCode, serviceType, amount, fee, total,
                currency, state, createdAt, null);
    }
}
