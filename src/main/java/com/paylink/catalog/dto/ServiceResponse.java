package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** API representation of a biller service and its input fields (FR-6, FR-7). */
@Schema(description = "Biller service configuration and required input fields")
public record ServiceResponse(
    @Schema(description = "Service UUID", example = "20000000-0000-0000-0000-000000000001")
        UUID id,
    @Schema(description = "Parent biller UUID", example = "10000000-0000-0000-0000-000000000001")
        UUID billerId,
    @Schema(description = "Service type", example = "ELECTRICITY") String type,
    @Schema(
            description = "Minimum payment amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "5.00")
        BigDecimal minAmount,
    @Schema(
            description = "Maximum payment amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "10000.00")
        BigDecimal maxAmount,
    @Schema(description = "Whether the service is active", example = "true") boolean active,
    @Schema(description = "Input fields required when inquiring/paying this service")
        List<InputFieldResponse> inputFields) {}
