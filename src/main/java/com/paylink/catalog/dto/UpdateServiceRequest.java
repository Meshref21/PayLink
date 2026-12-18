package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** Request payload to update an existing biller service (FR-6). */
@Schema(description = "Request payload to update an existing biller service")
public record UpdateServiceRequest(
    @Schema(description = "Updated service type name", example = "ELECTRICITY")
        @NotBlank
        String type,
    @Schema(
            description =
                "Minimum allowed payment amount (EGP, exact decimal, 2 places; <= maxAmount)",
            type = "number",
            example = "5.00")
        @NotNull
        @Positive
        BigDecimal minAmount,
    @Schema(
            description =
                "Maximum allowed payment amount (EGP, exact decimal, 2 places; >= minAmount)",
            type = "number",
            example = "10000.00")
        @NotNull
        @Positive
        BigDecimal maxAmount) {}
