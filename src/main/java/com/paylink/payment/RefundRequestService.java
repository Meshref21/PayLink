package com.paylink.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.audit.AuditRecorder;
import com.paylink.exceptions.PaymentNotFoundException;
import com.paylink.exceptions.RefundRequestNotFoundException;
import com.paylink.payment.dto.RefundRequestResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.WalletService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-27 customer refund requests on a Completed payment.
 *
 * <p>The customer only asks; nothing moves yet. A Support Employee approves or rejects.
 * Approval is the single place that moves a Completed payment to terminal REFUNDED:
 * the payment's total (bill amount + service fee, i.e. what the wallet was charged) is
 * credited back to the customer's available balance as a {@code REFUND} ledger entry,
 * the {@code COMPLETED -> REFUNDED} transition is recorded, the refund request is marked
 * APPROVED, the cached idempotency response is refreshed, and one audit row records who
 * approved it and why. Rejection leaves the payment Completed.</p>
 */
@Service
public class RefundRequestService {

  private final RefundRequestRepository refundRequests;
  private final PaymentRepository payments;
  private final PaymentStatusTransitionRepository transitions;
  private final WalletService walletService;
  private final AuditRecorder auditRecorder;
  private final PaymentOutcomeRecorder outcomes;
  private final PaymentStatusChangeRecorder statusChanges;

  public RefundRequestService(
      RefundRequestRepository refundRequests,
      PaymentRepository payments,
      PaymentStatusTransitionRepository transitions,
      WalletService walletService,
      AuditRecorder auditRecorder,
      IdempotencyRecordRepository idempotencyRecords,
      ObjectMapper objectMapper) {
    this(
        refundRequests,
        payments,
        transitions,
        walletService,
        auditRecorder,
        idempotencyRecords,
        objectMapper,
        null);
  }

  @Autowired
  public RefundRequestService(
      RefundRequestRepository refundRequests,
      PaymentRepository payments,
      PaymentStatusTransitionRepository transitions,
      WalletService walletService,
      AuditRecorder auditRecorder,
      IdempotencyRecordRepository idempotencyRecords,
      ObjectMapper objectMapper,
      PaymentStatusChangeRecorder statusChanges) {
    this.refundRequests = refundRequests;
    this.payments = payments;
    this.transitions = transitions;
    this.walletService = walletService;
    this.auditRecorder = auditRecorder;
    this.outcomes = new PaymentOutcomeRecorder(idempotencyRecords, objectMapper);
    this.statusChanges = statusChanges;
  }

  /** Customer asks for a Completed payment to be refunded. */
  @Transactional
  public RefundRequestResponse create(UUID customerId, UUID paymentId, String reason) {
    String cleanedReason = requireReason(reason);
    Payment payment =
        payments
            .findByIdForUpdate(paymentId)
            .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + paymentId));
    if (!payment.getCustomer().getId().equals(customerId)) {
      throw new AccessDeniedException("You can only request a refund for your own payment");
    }
    if (payment.getStatus() != PaymentStatus.COMPLETED) {
      throw new IllegalStateException(
          "Only a COMPLETED payment can be refunded; payment " + payment.getReferenceCode()
              + " is " + payment.getStatus());
    }
    if (refundRequests.existsByPayment_IdAndStatus(paymentId, RefundRequestStatus.PENDING)) {
      throw new IllegalStateException(
          "A refund request is already pending for payment " + payment.getReferenceCode());
    }

    RefundRequest saved;
    try {
      saved = refundRequests.saveAndFlush(
          new RefundRequest(payment, customerId, cleanedReason));
    } catch (DataIntegrityViolationException duplicate) {
      throw new IllegalStateException(
          "A refund request is already pending for payment " + payment.getReferenceCode());
    }
    auditRecorder.record(
        "customer:" + customerId,
        "REFUND_REQUESTED",
        "Requested refund for " + payment.getReferenceCode() + ": " + cleanedReason,
        "PAYMENT",
        payment.getReferenceCode());
    return toResponse(saved);
  }

  /** The owning customer's refund requests for one payment, newest first. */
  @Transactional(readOnly = true)
  public List<RefundRequestResponse> listForPayment(UUID customerId, UUID paymentId) {
    Payment payment =
        payments
            .findById(paymentId)
            .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + paymentId));
    if (!payment.getCustomer().getId().equals(customerId)) {
      throw new AccessDeniedException("You can only view refund requests for your own payment");
    }
    return refundRequests.findByPayment_IdOrderByRequestedAtDesc(paymentId).stream()
        .map(RefundRequestService::toResponse)
        .toList();
  }

  /** Support queue: all requests, optionally filtered by status, oldest first. */
  @Transactional(readOnly = true)
  public List<RefundRequestResponse> list(RefundRequestStatus status) {
    List<RefundRequest> found =
        status == null
            ? refundRequests.findAllByOrderByRequestedAtAsc()
            : refundRequests.findByStatusOrderByRequestedAtAsc(status);
    return found.stream().map(RefundRequestService::toResponse).toList();
  }

  /** Support Employee approves a pending request: payment becomes REFUNDED. */
  @Transactional
  public RefundRequestResponse approve(UUID supportId, UUID requestId, String note) {
    RefundRequest request =
        refundRequests
            .findByIdForUpdate(requestId)
            .orElseThrow(
                () -> new RefundRequestNotFoundException("Refund request not found: " + requestId));
    if (request.getStatus() != RefundRequestStatus.PENDING) {
      throw new IllegalStateException(
          "Refund request " + requestId + " is already " + request.getStatus());
    }
    Payment payment =
        payments
            .findByIdForUpdate(request.getPayment().getId())
            .orElseThrow(() -> new PaymentNotFoundException("Payment not found"));
    if (payment.getStatus() != PaymentStatus.COMPLETED) {
      throw new IllegalStateException(
          "Only a COMPLETED payment can be refunded; payment " + payment.getReferenceCode()
              + " is " + payment.getStatus());
    }

    String cleanedNote = normalizeNote(note);
    Money amount = payment.getTotalAmountMoney();
    String reference = payment.getReferenceCode();
    String why =
        "Refund request approved for " + reference + " (" + amount + "): " + request.getReason()
            + (cleanedNote == null ? "" : " | note: " + cleanedNote);

    walletService.refundPayment(
        payment.getWallet().getId(), payment.getId(), amount, "Refund for payment " + reference);
    payment.refund();
    String transitionReason = truncate(why);
    if (statusChanges != null) {
      statusChanges.record(payment, PaymentStatus.COMPLETED, PaymentStatus.REFUNDED, transitionReason);
    } else {
      transitions.save(
          new PaymentStatusTransition(
              payment, PaymentStatus.COMPLETED, PaymentStatus.REFUNDED, transitionReason));
    }
    payments.saveAndFlush(payment);

    request.setStatus(RefundRequestStatus.APPROVED);
    request.setReviewedBy(supportId);
    request.setReviewedAt(Instant.now());
    request.setReviewNote(cleanedNote);
    refundRequests.save(request);

    outcomes.updateIdempotency(payment);
    auditRecorder.record(
        "support:" + supportId, "PAYMENT_REFUNDED", why, "PAYMENT", reference);
    return toResponse(request);
  }

  /** Support Employee rejects a pending request; the payment stays COMPLETED. */
  @Transactional
  public RefundRequestResponse reject(UUID supportId, UUID requestId, String note) {
    RefundRequest request =
        refundRequests
            .findByIdForUpdate(requestId)
            .orElseThrow(
                () -> new RefundRequestNotFoundException("Refund request not found: " + requestId));
    if (request.getStatus() != RefundRequestStatus.PENDING) {
      throw new IllegalStateException(
          "Refund request " + requestId + " is already " + request.getStatus());
    }
    String cleanedNote = normalizeNote(note);
    request.setStatus(RefundRequestStatus.REJECTED);
    request.setReviewedBy(supportId);
    request.setReviewedAt(Instant.now());
    request.setReviewNote(cleanedNote);
    refundRequests.save(request);

    String reference = request.getPayment().getReferenceCode();
    auditRecorder.record(
        "support:" + supportId,
        "REFUND_REQUEST_REJECTED",
        "Rejected refund request for " + reference + ": " + request.getReason()
            + (cleanedNote == null ? "" : " | note: " + cleanedNote),
        "PAYMENT",
        reference);
    return toResponse(request);
  }

  private static RefundRequestResponse toResponse(RefundRequest request) {
    return new RefundRequestResponse(
        request.getId(),
        request.getPayment().getId(),
        request.getPayment().getReferenceCode(),
        request.getCustomerId(),
        request.getReason(),
        request.getStatus(),
        request.getRequestedAt(),
        request.getReviewedBy(),
        request.getReviewedAt(),
        request.getReviewNote());
  }

  private static String requireReason(String reason) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("reason is required");
    }
    String trimmed = reason.trim();
    if (trimmed.length() > 500) {
      throw new IllegalArgumentException("reason must be at most 500 characters");
    }
    return trimmed;
  }

  private static String normalizeNote(String note) {
    if (note == null || note.isBlank()) {
      return null;
    }
    String trimmed = note.trim();
    if (trimmed.length() > 500) {
      throw new IllegalArgumentException("note must be at most 500 characters");
    }
    return trimmed;
  }

  private static String truncate(String value) {
    return value.length() <= 255 ? value : value.substring(0, 255);
  }
}
