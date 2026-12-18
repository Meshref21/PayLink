package com.paylink.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Request payload to initiate and execute a bill payment from the wallet (FR-9). */
@Schema(description = "Bill payment request payload (EGP, min 5.00, max 10000.00)")
public record CreatePaymentRequest(
    @Schema(
            description = "Target biller service UUID",
            example = "20000000-0000-0000-0000-000000000001")
        @NotNull
        UUID serviceId,
    @Schema(
            description =
                "Bill amount (EGP, exact decimal, 2 places; min 5.00, max 10000.00)",
            type = "number",
            example = "250.50")
        @NotNull
        @Positive
        BigDecimal amount,
    @Schema(
            description = "Service-specific input fields (e.g. meterNumber or phone_number)",
            example = "{\"meterNumber\":\"1234567890\"}")
        @NotEmpty
        Map<String, String> inputFields) {}
