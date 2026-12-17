package com.paylink.biller.electroco.dto;

public record ElectroCoV2PaymentResponse(
        String billerTransactionId,
        String paymentReference,
        String paymentStatus) {
}
