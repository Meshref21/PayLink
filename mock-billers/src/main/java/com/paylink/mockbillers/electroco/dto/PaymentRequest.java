package com.paylink.mockbillers.electroco.dto;

import java.math.BigDecimal;

public record PaymentRequest(
        String meterNumber,
        String referenceId,
        BigDecimal amount) {
}
