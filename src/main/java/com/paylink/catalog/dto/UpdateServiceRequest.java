package com.paylink.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** Request payload to update an existing biller service (FR-6). */
public record UpdateServiceRequest(
    @NotBlank String type,
    @NotNull @Positive BigDecimal minAmount,
    @NotNull @Positive BigDecimal maxAmount) {}
