package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.account.Customer;
import com.paylink.audit.AuditRecorder;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.payment.dto.RefundRequestResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

class RefundRequestServiceTest {

  private final RefundRequestRepository refundRequests = mock(RefundRequestRepository.class);
  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final PaymentStatusTransitionRepository transitions =
      mock(PaymentStatusTransitionRepository.class);
  private final WalletService walletService = mock(WalletService.class);
  private final AuditRecorder audit = mock(AuditRecorder.class);
  private final IdempotencyRecordRepository idempotencyRecords =
      mock(IdempotencyRecordRepository.class);
  private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

  private final RefundRequestService service =
      new RefundRequestService(
          refundRequests, payments, transitions, walletService, audit, idempotencyRecords,
          objectMapper);

  private final UUID customerId = UUID.randomUUID();
  private final UUID supportId = UUID.randomUUID();
  private final UUID walletId = UUID.randomUUID();
  private final UUID paymentId = UUID.randomUUID();
  private final UUID requestId = UUID.randomUUID();
  private Payment payment;

  @BeforeEach
  void setUp() {
    Customer customer = new Customer();
    customer.setId(customerId);
    Wallet wallet = new Wallet();
    wallet.setId(walletId);
    wallet.setCurrency("EGP");
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    BillerService billerService =
        new BillerService(
            biller, "ELECTRICITY", new BigDecimal("1.00"), new BigDecimal("5000.00"));

    payment = new Payment(PaymentStatus.COMPLETED);
    payment.setId(paymentId);
    payment.setReferenceCode("PAY-REF-1");
    payment.setCustomer(customer);
    payment.setWallet(wallet);
    payment.setBiller(biller);
    payment.setService(billerService);
    payment.setAmount(new BigDecimal("250.50"));
    payment.setFeeAmount(new BigDecimal("2.50"));
    payment.setTotalAmount(new BigDecimal("253.00"));
    payment.setCreatedAt(Instant.now());
  }

  @Test
  void customerCanRequestRefundOfOwnCompletedPayment() {
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
    when(refundRequests.existsByPayment_IdAndStatus(paymentId, RefundRequestStatus.PENDING))
        .thenReturn(false);
    when(refundRequests.saveAndFlush(any(RefundRequest.class)))
        .thenAnswer(invocation -> {
          RefundRequest request = invocation.getArgument(0);
          request.setId(requestId);
          request.setRequestedAt(Instant.now());
          return request;
        });

    RefundRequestResponse response =
        service.create(customerId, paymentId, "  Charged twice  ");

    assertThat(response.id()).isEqualTo(requestId);
    assertThat(response.paymentId()).isEqualTo(paymentId);
    assertThat(response.referenceCode()).isEqualTo("PAY-REF-1");
    assertThat(response.reason()).isEqualTo("Charged twice");
    assertThat(response.status()).isEqualTo(RefundRequestStatus.PENDING);
    verify(audit).record(
        eq("customer:" + customerId),
        eq("REFUND_REQUESTED"),
        contains("PAY-REF-1"),
        eq("PAYMENT"),
        eq("PAY-REF-1"));
  }

  @Test
  void nonCompletedPaymentCannotBeRefundRequested() {
    payment.transitionTo(PaymentStatus.FAILED.toState());
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

    assertThatThrownBy(() -> service.create(customerId, paymentId, "reason"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("COMPLETED");

    verify(refundRequests, never()).saveAndFlush(any(RefundRequest.class));
    verifyNoInteractions(audit);
  }

  @Test
  void customerCannotRequestRefundForSomeoneElsesPayment() {
    Customer other = new Customer();
    other.setId(UUID.randomUUID());
    payment.setCustomer(other);
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

    assertThatThrownBy(() -> service.create(customerId, paymentId, "reason"))
        .isInstanceOf(AccessDeniedException.class);

    verify(refundRequests, never()).saveAndFlush(any(RefundRequest.class));
  }

  @Test
  void secondPendingRequestForSamePaymentIsRejected() {
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
    when(refundRequests.existsByPayment_IdAndStatus(paymentId, RefundRequestStatus.PENDING))
        .thenReturn(true);

    assertThatThrownBy(() -> service.create(customerId, paymentId, "reason"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already pending");

    verify(refundRequests, never()).saveAndFlush(any(RefundRequest.class));
  }

  @Test
  void supportApprovalRefundsCompletedPaymentCreditsWalletAndAudits() {
    RefundRequest request = pendingRequest();
    IdempotencyRecord record =
        new IdempotencyRecord("key-1", customerId, "hash", paymentId, "{\"state\":\"COMPLETED\"}");
    when(refundRequests.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
    when(idempotencyRecords.findByPaymentId(paymentId)).thenReturn(Optional.of(record));

    RefundRequestResponse response =
        service.approve(supportId, requestId, "  Verified with customer  ");

    assertThat(response.status()).isEqualTo(RefundRequestStatus.APPROVED);
    assertThat(response.reviewedBy()).isEqualTo(supportId);
    assertThat(response.reviewedAt()).isNotNull();
    assertThat(response.reviewNote()).isEqualTo("Verified with customer");
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);

    verify(walletService)
        .refundPayment(
            walletId, paymentId, Money.egp("253.00"), "Refund for payment PAY-REF-1");

    ArgumentCaptor<PaymentStatusTransition> transition =
        ArgumentCaptor.forClass(PaymentStatusTransition.class);
    verify(transitions).save(transition.capture());
    assertThat(transition.getValue().getFromState()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(transition.getValue().getToState()).isEqualTo(PaymentStatus.REFUNDED);
    assertThat(transition.getValue().getReason())
        .contains("Charged twice")
        .contains("Verified with customer");

    verify(payments).saveAndFlush(payment);
    verify(refundRequests).save(request);
    verify(audit).record(
        eq("support:" + supportId),
        eq("PAYMENT_REFUNDED"),
        contains("Charged twice"),
        eq("PAYMENT"),
        eq("PAY-REF-1"));
    assertThat(record.getOriginalResult()).contains("\"state\":\"REFUNDED\"");
  }

  @Test
  void approvingAlreadyReviewedRequestDoesNothing() {
    RefundRequest request = pendingRequest();
    request.setStatus(RefundRequestStatus.REJECTED);
    when(refundRequests.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));

    assertThatThrownBy(() -> service.approve(supportId, requestId, null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("already REJECTED");

    verifyNoInteractions(walletService, payments, transitions, audit);
  }

  @Test
  void approvingWhenPaymentNoLongerCompletedDoesNotCreditWallet() {
    RefundRequest request = pendingRequest();
    payment.transitionTo(PaymentStatus.REFUNDED.toState());
    when(refundRequests.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));

    assertThatThrownBy(() -> service.approve(supportId, requestId, null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("COMPLETED");

    verifyNoInteractions(walletService, transitions, audit);
  }

  @Test
  void supportRejectionLeavesPaymentCompletedAndAudits() {
    RefundRequest request = pendingRequest();
    when(refundRequests.findByIdForUpdate(requestId)).thenReturn(Optional.of(request));

    RefundRequestResponse response = service.reject(supportId, requestId, "Not eligible");

    assertThat(response.status()).isEqualTo(RefundRequestStatus.REJECTED);
    assertThat(response.reviewedBy()).isEqualTo(supportId);
    assertThat(response.reviewNote()).isEqualTo("Not eligible");
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
    verify(refundRequests).save(request);
    verify(audit).record(
        eq("support:" + supportId),
        eq("REFUND_REQUEST_REJECTED"),
        contains("PAY-REF-1"),
        eq("PAYMENT"),
        eq("PAY-REF-1"));
    verifyNoInteractions(walletService, payments);
  }

  private RefundRequest pendingRequest() {
    RefundRequest request = new RefundRequest(payment, customerId, "Charged twice");
    request.setId(requestId);
    return request;
  }
}
