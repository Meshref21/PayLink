package com.paylink.catalog.dto;

import java.util.UUID;

/** API representation of a biller (FR-6, FR-7). */
public record BillerResponse(UUID id, String name, String code, boolean active) {}
