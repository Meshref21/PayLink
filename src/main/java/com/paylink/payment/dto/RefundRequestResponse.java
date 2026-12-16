package com.paylink.payment.dto;

import com.paylink.payment.RefundRequestStatus;
import java.time.Instant;
import java.util.UUID;

/** A refund request as returned to the customer and to support (FR-27). */
public record RefundRequestResponse(
    UUID id,
    UUID paymentId,
    String referenceCode,
    UUID customerId,
    String reason,
    RefundRequestStatus status,
    Instant requestedAt,
    UUID reviewedBy,
    Instant reviewedAt,
    String reviewNote) {}
