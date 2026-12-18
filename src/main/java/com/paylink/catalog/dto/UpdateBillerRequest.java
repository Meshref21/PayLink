package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Request payload to update a biller's display name (FR-6). */
@Schema(description = "Request payload to update a biller display name")
public record UpdateBillerRequest(
    @Schema(description = "Updated display name", example = "ElectroCo Egypt")
        @NotBlank
        String name) {}
