package com.paylink.catalog.dto;

import jakarta.validation.constraints.NotBlank;

/** Request payload to update a biller's display name (FR-6). */
public record UpdateBillerRequest(@NotBlank String name) {}
