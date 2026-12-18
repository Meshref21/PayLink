package com.paylink.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.account.AccountStatus;
import com.paylink.account.Admin;
import com.paylink.account.Customer;
import com.paylink.account.Role;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.audit.AuditLog;
import com.paylink.audit.AuditLogRepository;
import com.paylink.audit.AuditRecorder;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.exceptions.PaymentNotFoundException;
import com.paylink.exceptions.SupportAccountNotFoundException;
import com.paylink.exceptions.SupportActionNotPermittedException;
import com.paylink.notification.Notification;
import com.paylink.notification.NotificationChannel;
import com.paylink.notification.NotificationEventType;
import com.paylink.notification.NotificationRepository;
import com.paylink.notification.NotificationStatus;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.payment.PaymentStatusTransition;
import com.paylink.payment.PaymentStatusTransitionRepository;
import com.paylink.support.dto.PaymentHistoryResponse;
import com.paylink.wallet.LedgerEntry;
import com.paylink.wallet.LedgerEntryRepository;
import com.paylink.wallet.LedgerEntryType;
import com.paylink.wallet.Wallet;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** FR-20 (search + full history) and FR-21 (block/unblock) support flows. */
@ExtendWith(MockitoExtension.class)
class SupportServiceTest {

  @Mock private UserRepository users;
  @Mock private PaymentRepository payments;
  @Mock private PaymentStatusTransitionRepository transitions;
  @Mock private LedgerEntryRepository ledgerEntries;
  @Mock private NotificationRepository notifications;
  @Mock private AuditLogRepository auditLogs;
  @Mock private AuditRecorder auditRecorder;

  @InjectMocks private SupportService service;

  private UUID supportId;
  private Payment payment;

  @BeforeEach
  void setUp() {
    supportId = UUID.randomUUID();
    payment = new Payment(PaymentStatus.COMPLETED);
    payment.setReferenceCode("PAY-1");
    payment.setIdempotencyKey("IDE-1");
    payment.setCustomer(new Customer());
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    payment.setBiller(biller);
    payment.setService(new BillerService(
        biller, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("10000.00")));
    payment.setAmount(new BigDecimal("350.00"));
    payment.setFeeAmount(new BigDecimal("2.50"));
    payment.setTotalAmount(new BigDecimal("352.50"));
    payment.setCreatedAt(Instant.parse("2026-12-17T09:00:00Z"));
    payment.setUpdatedAt(Instant.parse("2026-12-17T09:01:00Z"));
    payment.setWallet(wallet("EGP"));
  }

  private Wallet wallet(String currency) {
    Wallet wallet = new Wallet();
    wallet.setCurrency(currency);
    return wallet;
  }

  private LedgerEntry movement(
      LedgerEntryType type, String amount, String reference, Instant createdAt) {
    LedgerEntry entry = new LedgerEntry();
    entry.setId(UUID.randomUUID());
    entry.setEntryType(type);
    entry.setBalanceBucket(com.paylink.wallet.BalanceBucket.AVAILABLE);
    entry.setDirection(com.paylink.wallet.EntryDirection.CREDIT);
    entry.setAmount(new BigDecimal(amount));
    entry.setCurrency("EGP");
    entry.setReferenceCode(reference);
    entry.setDescription(reference);
    entry.setCreatedAt(createdAt);
    return entry;
  }

  @Test
  void searchAssemblesFullHistoryAndAuditsTheSearch() {
    when(payments.findByReferenceCode("PAY-1")).thenReturn(Optional.of(payment));

    PaymentStatusTransition transition = new PaymentStatusTransition(
        payment, PaymentStatus.FUNDS_HELD, PaymentStatus.SENT_TO_BILLER, "biller called");
    transition.setId(UUID.randomUUID());
    transition.setChangedAt(Instant.parse("2026-12-17T09:00:30Z"));
    when(transitions.findByPaymentIdOrderByChangedAtAscIdAsc(payment.getId()))
        .thenReturn(List.of(transition));

    when(ledgerEntries.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId()))
        .thenReturn(List.of(
            movement(LedgerEntryType.HOLD_PLACED, "352.50", "HOLD-1",
                Instant.parse("2026-12-17T09:00:10Z")),
            movement(LedgerEntryType.COMMISSION, "1.00", "COMM-1",
                Instant.parse("2026-12-17T09:00:40Z"))));

    Notification notification = new Notification();
    notification.setId(UUID.randomUUID());
    notification.setEventType(NotificationEventType.COMPLETED);
    notification.setChannel(NotificationChannel.SMS);
    notification.setStatus(NotificationStatus.DELIVERED);
    notification.setRetryCount(1);
    notification.setSentAt(Instant.parse("2026-12-17T09:00:45Z"));
    notification.setCreatedAt(Instant.parse("2026-12-17T09:00:41Z"));
    when(notifications.findByPayment_IdOrderByCreatedAtAscIdAsc(payment.getId()))
        .thenReturn(List.of(notification));

    AuditLog auditLog = mock(AuditLog.class);
    when(auditLog.getId()).thenReturn(1L);
    when(auditLog.getWho()).thenReturn("system");
    when(auditLog.getAction()).thenReturn("PAYMENT_COMPLETED");
    when(auditLog.getWhy()).thenReturn("biller confirmed");
    when(auditLog.getEntityType()).thenReturn("PAYMENT");
    when(auditLog.getEntityId()).thenReturn("PAY-1");
    when(auditLog.getOccurredAt()).thenReturn(LocalDateTime.ofInstant(
        Instant.parse("2026-12-17T09:00:39Z"), ZoneOffset.UTC));
    when(auditLogs.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("PAYMENT", "PAY-1"))
        .thenReturn(List.of(auditLog));

    PaymentHistoryResponse response = service.paymentHistory(supportId, "PAY-1");

    assertThat(response.payment().referenceCode()).isEqualTo("PAY-1");
    assertThat(response.payment().billerCode()).isEqualTo("ELECTROCO");
    assertThat(response.payment().commissionAmount()).isEqualByComparingTo("1.00");
    assertThat(response.payment().status()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(response.history()).extracting(PaymentHistoryResponse.PaymentHistoryEvent::type)
        .containsExactly(
            "LEDGER_ENTRY", "STATUS_TRANSITION", "AUDIT", "LEDGER_ENTRY", "NOTIFICATION");
    verify(auditRecorder).record(eq("support:" + supportId), eq("PAYMENT_SEARCH"),
        eq("Searched payment reference PAY-1"), eq("PAYMENT"), eq("PAY-1"));
  }

  @Test
  void searchOfUnknownReferenceThrowsNotFoundButStillAudits() {
    when(payments.findByReferenceCode("NOPE")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.paymentHistory(supportId, "NOPE"))
        .isInstanceOf(PaymentNotFoundException.class)
        .hasMessageContaining("NOPE");
    verify(auditRecorder).record(eq("support:" + supportId), eq("PAYMENT_SEARCH"),
        any(), eq("PAYMENT_REFERENCE"), eq("NOPE"));
  }

  @Test
  void lookupByPhoneFindsTheAccount() {
    Customer customer = new Customer();
    when(users.findByPhoneNumber("01012345678")).thenReturn(Optional.of(customer));

    assertThat(service.lookupByPhoneNumber("01012345678")).isPresent();
    assertThat(service.lookupByPhoneNumber("01999999999")).isEmpty();
  }

  @Test
  void supportBlocksACustomerAccount() {
    Customer customer = new Customer();
    UUID accountId = UUID.randomUUID();
    when(users.findById(accountId)).thenReturn(Optional.of(customer));

    var response = service.block(supportId, accountId, "suspicious activity");

    assertThat(response.status()).isEqualTo(AccountStatus.BLOCKED);
    verify(users).save(customer);
    verify(auditRecorder).record(eq("support:" + supportId), eq("ACCOUNT_BLOCKED"),
        eq("suspicious activity"), eq("USER"), eq(accountId.toString()));
  }

  @Test
  void supportUnblocksAnAgentAccount() {
    com.paylink.account.Agent agent = new com.paylink.account.Agent();
    UUID accountId = UUID.randomUUID();
    when(users.findById(accountId)).thenReturn(Optional.of(agent));

    var response = service.unblock(supportId, accountId, "resolved");

    assertThat(response.status()).isEqualTo(AccountStatus.ACTIVE);
    verify(auditRecorder).record(eq("support:" + supportId), eq("ACCOUNT_UNBLOCKED"),
        eq("resolved"), eq("USER"), eq(accountId.toString()));
  }

  @Test
  void supportCannotBlockAdminAccounts() {
    Admin admin = new Admin();
    UUID accountId = UUID.randomUUID();
    when(users.findById(accountId)).thenReturn(Optional.of(admin));

    assertThatThrownBy(() -> service.block(supportId, accountId, "nope"))
        .isInstanceOf(SupportActionNotPermittedException.class)
        .hasMessageContaining("customer and agent");
    verify(users, org.mockito.Mockito.never()).save(any(User.class));
  }

  @Test
  void blockingAnUnknownAccountFails() {
    UUID accountId = UUID.randomUUID();
    when(users.findById(accountId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.block(supportId, accountId, "reason"))
        .isInstanceOf(SupportAccountNotFoundException.class)
        .hasMessageContaining("Account not found");
  }
}
