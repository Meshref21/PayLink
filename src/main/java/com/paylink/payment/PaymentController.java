package com.paylink.payment;

import com.paylink.payment.dto.BillInquiryRequest;
import com.paylink.payment.dto.BillInquiryResponse;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Customer and agent endpoints for bill inquiry (FR-8) and bill payment (FR-9). */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

  private final PaymentOrchestrator orchestrator;

  /** Creates the controller backed by {@link PaymentOrchestrator}. */
  public PaymentController(PaymentOrchestrator orchestrator) {
    this.orchestrator = orchestrator;
  }

  /** Queries the biller for the amount due, fee, and total before paying (FR-8). */
  @PostMapping("/inquire")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(summary = "Inquire bill amount, service fee, and total")
  public BillInquiryResponse inquire(
      @AuthenticationPrincipal Jwt principal,
      @Valid @RequestBody BillInquiryRequest request) {
    return orchestrator.inquireBill(userIdFrom(principal), request);
  }

  /** Pays a bill from the authenticated user's wallet (FR-9, FR-12). */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(summary = "Pay a bill from wallet")
  public PaymentResponse pay(
      @AuthenticationPrincipal Jwt principal,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody CreatePaymentRequest request) {
    return orchestrator.payBill(userIdFrom(principal), request, idempotencyKey);
  }

  private static UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
