package com.paylink.support;

import com.paylink.account.AccountStatus;
import com.paylink.account.Role;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.audit.AuditLog;
import com.paylink.audit.AuditLogRepository;
import com.paylink.audit.AuditRecorder;
import com.paylink.exceptions.PaymentNotFoundException;
import com.paylink.exceptions.SupportAccountNotFoundException;
import com.paylink.exceptions.SupportActionNotPermittedException;
import com.paylink.notification.Notification;
import com.paylink.notification.NotificationRepository;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatusTransition;
import com.paylink.payment.PaymentStatusTransitionRepository;
import com.paylink.support.dto.AccountStatusResponse;
import com.paylink.support.dto.PaymentHistoryResponse;
import com.paylink.support.dto.PaymentHistoryResponse.AuditEvent;
import com.paylink.support.dto.PaymentHistoryResponse.LedgerMovement;
import com.paylink.support.dto.PaymentHistoryResponse.NotificationOutcome;
import com.paylink.support.dto.PaymentHistoryResponse.PaymentDetails;
import com.paylink.support.dto.PaymentHistoryResponse.PaymentHistoryEvent;
import com.paylink.support.dto.PaymentHistoryResponse.StatusTransition;
import com.paylink.wallet.EntryDirection;
import com.paylink.wallet.LedgerEntry;
import com.paylink.wallet.LedgerEntryRepository;
import com.paylink.wallet.LedgerEntryType;
import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportService {

  private static final String ACTOR_PREFIX = "support:";
  private static final int AUDIT_ENTITY_ID_MAX = 50;

  private final UserRepository users;
  private final PaymentRepository payments;
  private final PaymentStatusTransitionRepository transitions;
  private final LedgerEntryRepository ledgerEntries;
  private final NotificationRepository notifications;
  private final AuditLogRepository auditLogs;
  private final AuditRecorder auditRecorder;

  public SupportService(
      UserRepository users,
      PaymentRepository payments,
      PaymentStatusTransitionRepository transitions,
      LedgerEntryRepository ledgerEntries,
      NotificationRepository notifications,
      AuditLogRepository auditLogs,
      AuditRecorder auditRecorder) {
    this.users = users;
    this.payments = payments;
    this.transitions = transitions;
    this.ledgerEntries = ledgerEntries;
    this.notifications = notifications;
    this.auditLogs = auditLogs;
    this.auditRecorder = auditRecorder;
  }

  @Transactional(noRollbackFor = PaymentNotFoundException.class)
  public PaymentHistoryResponse paymentHistory(UUID supportId, String referenceCode) {
    Payment payment = payments.findByReferenceCode(referenceCode).orElse(null);
    String auditTargetType = payment == null ? "PAYMENT_REFERENCE" : "PAYMENT";
    String auditTargetId =
        payment == null
            ? (referenceCode.length() <= AUDIT_ENTITY_ID_MAX ? referenceCode : null)
            : (referenceCode.length() <= AUDIT_ENTITY_ID_MAX
                ? referenceCode
                : payment.getId().toString());
    auditRecorder.record(
        actor(supportId),
        "PAYMENT_SEARCH",
        "Searched payment reference " + referenceCode,
        auditTargetType,
        auditTargetId);

    if (payment == null) {
      throw new PaymentNotFoundException(
          "Payment not found for reference: " + referenceCode);
    }

    List<LedgerEntry> movements =
        ledgerEntries.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId());
    BigDecimal commission =
        movements.stream()
            .filter(
                entry ->
                    entry.getEntryType() == LedgerEntryType.COMMISSION
                        && entry.getDirection() == EntryDirection.CREDIT)
            .map(LedgerEntry::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

    List<PaymentHistoryEvent> history = new ArrayList<>();
    for (PaymentStatusTransition transition :
        transitions.findByPaymentIdOrderByChangedAtAscIdAsc(payment.getId())) {
      history.add(transitionEvent(transition));
    }
    for (LedgerEntry movement : movements) {
      history.add(ledgerEvent(movement));
    }
    for (Notification notification :
        notifications.findByPayment_IdOrderByCreatedAtAscIdAsc(payment.getId())) {
      history.add(notificationEvent(notification));
    }
    for (AuditLog audit :
        auditLogs.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc(
            "PAYMENT", payment.getReferenceCode())) {
      history.add(auditEvent(audit));
    }
    history.sort(
        Comparator.comparing(PaymentHistoryEvent::occurredAt)
            .thenComparing(PaymentHistoryEvent::type)
            .thenComparing(PaymentHistoryEvent::eventId));

    String billerCode =
        payment.getBiller() != null
            ? payment.getBiller().getCode()
            : payment.getService().getBiller().getCode();
    PaymentDetails details =
        new PaymentDetails(
            payment.getId(),
            payment.getReferenceCode(),
            payment.getIdempotencyKey(),
            payment.getCustomer().getId(),
            payment.getAgent() == null ? null : payment.getAgent().getId(),
            billerCode,
            payment.getService().getType(),
            payment.getAmount(),
            payment.getFeeAmount(),
            payment.getTotalAmount(),
            commission,
            payment.getWallet().getCurrency(),
            payment.getStatus(),
            payment.getCreatedAt(),
            payment.getUpdatedAt());
    return new PaymentHistoryResponse(details, List.copyOf(history));
  }

  @Transactional
  public AccountStatusResponse block(UUID supportId, UUID accountId, String reason) {
    return updateAccountStatus(supportId, accountId, AccountStatus.BLOCKED, reason);
  }

  /** FR-21 helper: resolves a customer or agent account by phone for the support UI. */
  @Transactional(readOnly = true)
  public Optional<User> lookupByPhoneNumber(String phoneNumber) {
    return users.findByPhoneNumber(phoneNumber);
  }

  @Transactional
  public AccountStatusResponse unblock(UUID supportId, UUID accountId, String reason) {
    return updateAccountStatus(supportId, accountId, AccountStatus.ACTIVE, reason);
  }

  private AccountStatusResponse updateAccountStatus(
      UUID supportId, UUID accountId, AccountStatus status, String reason) {
    User account =
        users
            .findById(accountId)
            .orElseThrow(
                () ->
                    new SupportAccountNotFoundException(
                        "Account not found: " + accountId));
    if (account.getRole() != Role.CUSTOMER && account.getRole() != Role.AGENT) {
      throw new SupportActionNotPermittedException(
          "Support can only block or unblock customer and agent accounts");
    }

    account.setStatus(status);
    users.save(account);
    auditRecorder.record(
        actor(supportId),
        status == AccountStatus.BLOCKED ? "ACCOUNT_BLOCKED" : "ACCOUNT_UNBLOCKED",
        reason,
        "USER",
        accountId.toString());
    return new AccountStatusResponse(accountId, status);
  }

  private static String actor(UUID supportId) {
    return ACTOR_PREFIX + supportId;
  }

  private static PaymentHistoryEvent transitionEvent(PaymentStatusTransition transition) {
    return new PaymentHistoryEvent(
        "STATUS_TRANSITION",
        transition.getId().toString(),
        transition.getChangedAt(),
        new StatusTransition(
            transition.getFromState(), transition.getToState(), transition.getReason()),
        null,
        null,
        null);
  }

  private static PaymentHistoryEvent ledgerEvent(LedgerEntry movement) {
    return new PaymentHistoryEvent(
        "LEDGER_ENTRY",
        movement.getId().toString(),
        movement.getCreatedAt(),
        null,
        new LedgerMovement(
            movement.getEntryType(),
            movement.getBalanceBucket(),
            movement.getDirection(),
            movement.getAmount(),
            movement.getCurrency(),
            movement.getReferenceCode(),
            movement.getDescription()),
        null,
        null);
  }

  private static PaymentHistoryEvent notificationEvent(Notification notification) {
    return new PaymentHistoryEvent(
        "NOTIFICATION",
        notification.getId().toString(),
        notification.getCreatedAt(),
        null,
        null,
        new NotificationOutcome(
            notification.getEventType(),
            notification.getChannel(),
            notification.getStatus(),
            notification.getRetryCount(),
            notification.getLastError(),
            notification.getSentAt()),
        null);
  }

  private static PaymentHistoryEvent auditEvent(AuditLog audit) {
    return new PaymentHistoryEvent(
        "AUDIT",
        audit.getId().toString(),
        audit.getOccurredAt().toInstant(ZoneOffset.UTC),
        null,
        null,
        null,
        new AuditEvent(
            audit.getWho(),
            audit.getAction(),
            audit.getWhy(),
            audit.getEntityType(),
            audit.getEntityId()));
  }
}
