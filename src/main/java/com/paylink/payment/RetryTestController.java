package com.paylink.payment;

import java.time.Instant;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/retries")
@PreAuthorize("hasRole('ADMIN')")
public class RetryTestController {

  private final RetryScheduler retryScheduler;
  private final PaymentRepository payments;

  public RetryTestController(RetryScheduler retryScheduler, PaymentRepository payments) {
    this.retryScheduler = retryScheduler;
    this.payments = payments;
  }

  @PostMapping("/{paymentId}/schedule")
  public RetryStatusResponse schedule(@PathVariable UUID paymentId) {
    retryScheduler.schedulePayment(paymentId);
    return status(paymentId);
  }

  @PostMapping("/{paymentId}/run")
  public RetryActionResponse run(
      @PathVariable UUID paymentId,
      @RequestParam(defaultValue = "1") int attempt) {
    RetryCommand.Outcome outcome = retryScheduler.runNow(paymentId, attempt);
    return new RetryActionResponse(paymentId, attempt, outcome, status(paymentId));
  }

  @GetMapping("/{paymentId}")
  public RetryStatusResponse status(@PathVariable UUID paymentId) {
    Payment payment = payments.findById(paymentId)
        .orElseThrow(() -> new IllegalArgumentException("Payment not found: " + paymentId));
    return new RetryStatusResponse(
        payment.getId(),
        payment.getReferenceCode(),
        payment.getStatus(),
        payment.getRetryAttempts(),
        payment.getNextRetryAt(),
        payment.getUpdatedAt());
  }

  public record RetryActionResponse(
      UUID paymentId,
      int attempt,
      RetryCommand.Outcome outcome,
      RetryStatusResponse payment) {}

  public record RetryStatusResponse(
      UUID paymentId,
      String referenceCode,
      PaymentStatus state,
      int retryAttempts,
      Instant nextRetryAt,
      Instant updatedAt) {}
}
