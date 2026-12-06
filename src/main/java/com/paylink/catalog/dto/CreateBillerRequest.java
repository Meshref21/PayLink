package com.paylink.catalog.dto;

import jakarta.validation.constraints.NotBlank;

/** Request payload to create a biller (FR-6). */
public record CreateBillerRequest(@NotBlank String name, @NotBlank String code) {}
