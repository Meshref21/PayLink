package com.paylink.payment.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Request payload for bill inquiry showing amount, fee, and total (FR-8). */
public record BillInquiryRequest(
    @NotNull UUID serviceId,
    BigDecimal amount,
    @NotEmpty Map<String, String> inputFields) {}
