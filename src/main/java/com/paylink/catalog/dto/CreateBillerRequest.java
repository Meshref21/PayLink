package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Request payload to create a biller (FR-6). */
@Schema(description = "Request payload to create a new biller")
public record CreateBillerRequest(
    @Schema(description = "Display name", example = "GasCo") @NotBlank String name,
    @Schema(description = "Unique biller code", example = "GASCO") @NotBlank String code) {}
