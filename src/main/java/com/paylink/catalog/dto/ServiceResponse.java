package com.paylink.catalog.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** API representation of a biller service and its input fields (FR-6, FR-7). */
public record ServiceResponse(
    UUID id,
    UUID billerId,
    String type,
    BigDecimal minAmount,
    BigDecimal maxAmount,
    boolean active,
    List<InputFieldResponse> inputFields) {}
