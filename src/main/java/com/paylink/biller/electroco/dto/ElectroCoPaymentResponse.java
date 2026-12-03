package com.paylink.biller.electroco.dto;

public record ElectroCoPaymentResponse(
        String transactionId,
        String referenceId,
        String status) {
}
