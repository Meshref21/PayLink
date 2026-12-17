package com.paylink.mockbillers.electroco.dto;

public record PaymentV2Request(
        String meterId,
        String paymentReference,
        long amountPiasters) {
}
