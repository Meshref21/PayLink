package com.paylink.support.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.paylink.payment.PaymentStatus;
import com.paylink.wallet.BalanceBucket;
import com.paylink.wallet.EntryDirection;
import com.paylink.wallet.LedgerEntryType;
import com.paylink.notification.NotificationChannel;
import com.paylink.notification.NotificationEventType;
import com.paylink.notification.NotificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PaymentHistoryResponse(PaymentDetails payment, List<PaymentHistoryEvent> history) {

  public record PaymentDetails(
      UUID paymentId,
      String referenceCode,
      String idempotencyKey,
      UUID customerId,
      UUID agentId,
      String billerCode,
      String serviceType,
      BigDecimal amount,
      BigDecimal feeAmount,
      BigDecimal totalAmount,
      BigDecimal commissionAmount,
      String currency,
      PaymentStatus status,
      Instant createdAt,
      Instant updatedAt) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record PaymentHistoryEvent(
      String type,
      String eventId,
      Instant occurredAt,
      StatusTransition statusTransition,
      LedgerMovement ledgerMovement,
      NotificationOutcome notificationOutcome,
      AuditEvent auditEvent) {}

  public record StatusTransition(
      PaymentStatus fromState, PaymentStatus toState, String reason) {}

  public record LedgerMovement(
      LedgerEntryType entryType,
      BalanceBucket balanceBucket,
      EntryDirection direction,
      BigDecimal amount,
      String currency,
      String referenceCode,
      String description) {}

  public record NotificationOutcome(
      NotificationEventType eventType,
      NotificationChannel channel,
      NotificationStatus status,
      int retryCount,
      String lastError,
      Instant sentAt) {}

  public record AuditEvent(
      String who, String action, String reason, String targetType, String targetId) {}
}
