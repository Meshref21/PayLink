package com.paylink.payment.dto;

import com.paylink.payment.RefundRequestStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** A refund request as returned to the customer and to support (FR-27). */
@Schema(description = "Refund request details and review status")
public record RefundRequestResponse(
    @Schema(
            description = "Refund request UUID",
            example = "4c2d5e10-8a11-4b21-9b1c-000000000001")
        UUID id,
    @Schema(
            description = "Target payment UUID",
            example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        UUID paymentId,
    @Schema(
            description = "Payment reference code",
            example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        String referenceCode,
    @Schema(
            description = "Customer user UUID",
            example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID customerId,
    @Schema(description = "Customer-submitted reason", example = "Paid wrong meter number")
        String reason,
    @Schema(description = "Current refund request status", example = "PENDING")
        RefundRequestStatus status,
    @Schema(description = "Submission timestamp", example = "2026-12-18T12:05:00Z")
        Instant requestedAt,
    @Schema(
            description = "Support employee UUID who reviewed the request",
            types = {"string", "null"},
            format = "uuid",
            example = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d")
        UUID reviewedBy,
    @Schema(
            description = "Review timestamp",
            types = {"string", "null"},
            format = "date-time",
            example = "2026-12-18T12:15:00Z")
        Instant reviewedAt,
    @Schema(
            description = "Optional support review note",
            types = {"string", "null"},
            example = "Verified with biller")
        String reviewNote) {}
