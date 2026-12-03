package com.paylink.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Request item to add or edit a service input field (FR-6). */
public record InputFieldRequest(
    @NotBlank String name,
    @NotBlank String type,
    @NotNull Boolean required,
    String validationPattern) {}
