package com.paylink.biller.electroco.dto;

import java.math.BigDecimal;

public record ElectroCoPaymentRequest(
        String meterNumber,
        String referenceId,
        BigDecimal amount) {
}
