package com.paylink.biller.electroco.dto;

public record ElectroCoV2PaymentRequest(
        String meterId,
        String paymentReference,
        long amountPiasters) {
}
