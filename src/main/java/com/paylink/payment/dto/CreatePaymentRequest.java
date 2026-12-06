package com.paylink.payment.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Request payload to initiate and execute a bill payment from the wallet (FR-9). */
public record CreatePaymentRequest(
    @NotNull UUID serviceId,
    @NotNull @Positive BigDecimal amount,
    @NotEmpty Map<String, String> inputFields) {}
