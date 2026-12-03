package com.paylink.catalog.dto;

import java.util.UUID;

/** API representation of a service input field (FR-6, FR-7). */
public record InputFieldResponse(
    UUID id, String name, String type, boolean required, String validationPattern) {}
