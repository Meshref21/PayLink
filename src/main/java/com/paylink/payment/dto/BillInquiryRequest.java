package com.paylink.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Request payload for bill inquiry showing amount, fee, and total (FR-8). */
@Schema(description = "Bill inquiry request payload")
public record BillInquiryRequest(
    @Schema(
            description = "Target biller service UUID",
            example = "20000000-0000-0000-0000-000000000001")
        @NotNull
        UUID serviceId,
    @Schema(
            description =
                "Optional inquiry amount (EGP, exact decimal, 2 places). Required for top-up "
                    + "services; optional when the biller returns the amount due.",
            types = {"number", "null"},
            example = "100.00")
        BigDecimal amount,
    @Schema(
            description = "Service-specific input fields (e.g. meterNumber or phone_number)",
            example = "{\"meterNumber\":\"1234567890\"}")
        @NotEmpty
        Map<String, String> inputFields) {}
