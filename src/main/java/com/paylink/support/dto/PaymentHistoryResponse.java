package com.paylink.support.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.paylink.notification.NotificationChannel;
import com.paylink.notification.NotificationEventType;
import com.paylink.notification.NotificationStatus;
import com.paylink.payment.PaymentStatus;
import com.paylink.wallet.BalanceBucket;
import com.paylink.wallet.EntryDirection;
import com.paylink.wallet.LedgerEntryType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Payment details and chronological event timeline returned to Support. */
@Schema(description = "Payment summary and unified chronological audit/ledger/notification timeline")
public record PaymentHistoryResponse(
    @Schema(description = "Core payment details") PaymentDetails payment,
    @Schema(description = "Chronological history events") List<PaymentHistoryEvent> history) {

  /** Summary of the payment record. */
  @Schema(description = "Payment metadata and monetary totals")
  public record PaymentDetails(
      @Schema(description = "Payment UUID", example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          UUID paymentId,
      @Schema(
              description = "Reference code",
              example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          String referenceCode,
      @Schema(description = "Idempotency key", example = "electro-1234567890-001")
          String idempotencyKey,
      @Schema(description = "Customer UUID", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          UUID customerId,
      @Schema(
              description = "Agent UUID if paid via agent",
              types = {"string", "null"},
              format = "uuid",
              example = "5fb95f64-5717-4562-b3fc-2c963f66afa9")
          UUID agentId,
      @Schema(description = "Biller code", example = "ELECTROCO") String billerCode,
      @Schema(description = "Service type", example = "ELECTRICITY") String serviceType,
      @Schema(
              description = "Bill principal amount (EGP, exact decimal, 2 places)",
              type = "number",
              example = "250.50")
          BigDecimal amount,
      @Schema(
              description = "Service fee (EGP, exact decimal, 2 places)",
              type = "number",
              example = "2.50")
          BigDecimal feeAmount,
      @Schema(
              description = "Total amount (EGP, exact decimal, 2 places)",
              type = "number",
              example = "253.00")
          BigDecimal totalAmount,
      @Schema(
              description = "Agent commission (EGP, exact decimal, 2 places)",
              type = "number",
              example = "0.00")
          BigDecimal commissionAmount,
      @Schema(description = "ISO-4217 currency", example = "EGP") String currency,
      @Schema(description = "Current payment state", example = "COMPLETED") PaymentStatus status,
      @Schema(description = "Creation timestamp", example = "2026-12-18T12:00:00Z")
          Instant createdAt,
      @Schema(description = "Last update timestamp", example = "2026-12-18T12:00:01Z")
          Instant updatedAt) {}

  /** Single timeline event (one of statusTransition, ledgerMovement, notificationOutcome, auditEvent). */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  @Schema(description = "Timeline event item")
  public record PaymentHistoryEvent(
      @Schema(
              description = "Event discriminator",
              allowableValues = {"STATUS_TRANSITION", "LEDGER_ENTRY", "NOTIFICATION", "AUDIT"},
              example = "STATUS_TRANSITION")
          String type,
      @Schema(description = "Source record UUID", example = "11111111-1111-1111-1111-111111111111")
          String eventId,
      @Schema(description = "Event timestamp", example = "2026-12-18T12:00:00Z")
          Instant occurredAt,
      @Schema(nullable = true) StatusTransition statusTransition,
      @Schema(nullable = true) LedgerMovement ledgerMovement,
      @Schema(nullable = true) NotificationOutcome notificationOutcome,
      @Schema(nullable = true) AuditEvent auditEvent) {}

  /** Payment state transition payload. */
  public record StatusTransition(
      @Schema(nullable = true, example = "SENT_TO_BILLER") PaymentStatus fromState,
      @Schema(example = "COMPLETED") PaymentStatus toState,
      @Schema(example = "Biller confirmed: EC-TX-1001") String reason) {}

  /** Wallet ledger movement payload. */
  public record LedgerMovement(
      LedgerEntryType entryType,
      BalanceBucket balanceBucket,
      EntryDirection direction,
      @Schema(
              description = "Movement amount (EGP, exact decimal, 2 places)",
              type = "number",
              example = "253.00")
          BigDecimal amount,
      @Schema(example = "EGP") String currency,
      @Schema(example = "LE-3fa85f64-5717-4562-b3fc-2c963f66afa6") String referenceCode,
      @Schema(example = "Hold for payment") String description) {}

  /** Notification delivery outcome payload. */
  public record NotificationOutcome(
      NotificationEventType eventType,
      NotificationChannel channel,
      NotificationStatus status,
      int retryCount,
      @Schema(nullable = true) String lastError,
      @Schema(nullable = true) Instant sentAt) {}

  /** Audit log entry payload. */
  public record AuditEvent(
      String who, String action, String reason, String targetType, String targetId) {}
}
