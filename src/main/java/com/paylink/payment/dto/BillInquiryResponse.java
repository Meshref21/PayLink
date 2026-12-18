package com.paylink.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;

/** Response payload for bill inquiry showing amount due, fee, and total (FR-8). */
@Schema(description = "Bill inquiry breakdown showing principal, service fee, and total in EGP")
public record BillInquiryResponse(
    @Schema(
            description = "Persisted inquiry identifier",
            example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID inquiryId,
    @Schema(description = "Biller code", example = "ELECTROCO") String billerCode,
    @Schema(description = "Service type", example = "ELECTRICITY") String serviceType,
    @Schema(
            description = "Bill principal amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "250.50")
        BigDecimal amount,
    @Schema(
            description = "Calculated service fee (EGP, exact decimal, 2 places)",
            type = "number",
            example = "2.50")
        BigDecimal fee,
    @Schema(
            description =
                "Total amount to be held/charged (amount + fee) (EGP, exact decimal, 2 places)",
            type = "number",
            example = "253.00")
        BigDecimal total,
    @Schema(description = "ISO-4217 currency code", example = "EGP") String currency,
    @Schema(description = "Status returned by the external biller", example = "UNPAID")
        String billerStatus,
    @Schema(
            description = "Optional message from the external biller",
            types = {"string", "null"},
            example = "Bill ready for payment")
        String message) {}
