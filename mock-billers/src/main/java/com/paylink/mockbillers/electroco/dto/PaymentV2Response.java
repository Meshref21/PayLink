package com.paylink.mockbillers.electroco.dto;

public record PaymentV2Response(
        String billerTransactionId,
        String paymentReference,
        String paymentStatus) {
}
