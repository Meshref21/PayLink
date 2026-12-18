package com.paylink.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Request item to add or edit a service input field (FR-6). */
@Schema(description = "Service input field definition")
public record InputFieldRequest(
    @Schema(description = "Field key sent in inputFields map", example = "meterNumber")
        @NotBlank
        String name,
    @Schema(description = "Input field data type (e.g. TEXT, PHONE)", example = "TEXT")
        @NotBlank
        String type,
    @Schema(description = "Whether the field is required", example = "true")
        @NotNull
        Boolean required,
    @Schema(
            description = "Optional regex validation pattern",
            example = "^[0-9]{8,12}$",
            nullable = true)
        String validationPattern) {}
