package com.paylink.mockbillers.electroco.dto;

public record PaymentResponse(
        String transactionId,
        String referenceId,
        String status) {
}
