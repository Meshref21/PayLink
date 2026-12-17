package com.paylink.payment;

import java.math.BigDecimal;
import java.util.UUID;

/** Durable event describing one persisted payment status transition. */
public record PaymentStatusChangedEvent(
    UUID eventId,
    UUID paymentId,
    PaymentStatus fromStatus,
    PaymentStatus status,
    UUID customerId,
    String phoneNumber,
    String email,
    String referenceCode,
    String billerCode,
    BigDecimal amount,
    String reason) {}
