package com.paylink.payment;

import java.math.BigDecimal;
import java.util.UUID;

/** Legacy in-memory event shape; durable status events use {@link PaymentStatusChangedEvent}. */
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
