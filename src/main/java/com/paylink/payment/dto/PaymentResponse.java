package com.paylink.payment.dto;

import com.paylink.payment.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response payload representing a payment and its lifecycle state (FR-9,
 * FR-11).
 */
@Schema(description = "Payment execution result and current lifecycle state")
public record PaymentResponse(
    @Schema(
            description = "Unique payment UUID",
            example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        UUID paymentId,
    @Schema(
            description = "Human-readable payment reference code",
            example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        String referenceCode,
    @Schema(description = "Biller code", example = "ELECTROCO") String billerCode,
    @Schema(description = "Service type", example = "ELECTRICITY") String serviceType,
    @Schema(
            description = "Principal bill amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "250.50")
        BigDecimal amount,
    @Schema(
            description = "Service fee (EGP, exact decimal, 2 places)",
            type = "number",
            example = "2.50")
        BigDecimal fee,
    @Schema(
            description = "Total debited/held (amount + fee) (EGP, exact decimal, 2 places)",
            type = "number",
            example = "253.00")
        BigDecimal total,
    @Schema(description = "ISO-4217 currency code", example = "EGP") String currency,
    @Schema(description = "Current payment lifecycle state", example = "COMPLETED")
        PaymentStatus state,
    @Schema(description = "UTC creation timestamp", example = "2026-12-18T12:00:00Z")
        Instant createdAt,
    @Schema(
            description =
                "Optional status message (e.g. \"Payment is being processed\" when state is UNKNOWN)",
            types = {"string", "null"},
            example = "Payment is being processed")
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
