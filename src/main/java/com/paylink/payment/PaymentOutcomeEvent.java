package com.paylink.payment;

import java.math.BigDecimal;
import java.util.UUID;

/** Published when a payment reaches a final outcome. */
public record PaymentOutcomeEvent(
    UUID paymentId,
    UUID customerId,
    String phoneNumber,
    String email,
    String referenceCode,
    String billerCode,
    BigDecimal amount,
    PaymentStatus status,
    String reason) {}
