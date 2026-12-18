package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** API representation of a service input field (FR-6, FR-7). */
@Schema(description = "Service input field metadata")
public record InputFieldResponse(
    @Schema(
            description = "Input field UUID",
            example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID id,
    @Schema(description = "Field key", example = "meterNumber") String name,
    @Schema(description = "Field type", example = "TEXT") String type,
    @Schema(description = "Whether the field is required", example = "true") boolean required,
    @Schema(
            description = "Optional regex validation pattern",
            example = "^[0-9]{8,12}$",
            nullable = true)
        String validationPattern) {}
