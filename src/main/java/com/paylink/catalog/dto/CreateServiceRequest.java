package com.paylink.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** Request payload to add a service under a biller (FR-6). */
public record CreateServiceRequest(
    @NotBlank String type,
    @NotNull @Positive BigDecimal minAmount,
    @NotNull @Positive BigDecimal maxAmount) {}
