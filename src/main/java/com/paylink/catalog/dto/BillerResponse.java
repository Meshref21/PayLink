package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** API representation of a biller (FR-6, FR-7). */
@Schema(description = "Biller catalog entry")
public record BillerResponse(
    @Schema(description = "Biller UUID", example = "10000000-0000-0000-0000-000000000001") UUID id,
    @Schema(description = "Display name", example = "ElectroCo") String name,
    @Schema(description = "Unique uppercase biller code", example = "ELECTROCO") String code,
    @Schema(description = "Whether the biller is active and visible", example = "true")
        boolean active) {}
