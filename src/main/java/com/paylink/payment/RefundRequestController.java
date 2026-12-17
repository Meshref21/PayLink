package com.paylink.payment;

import com.paylink.payment.dto.CreateRefundRequestRequest;
import com.paylink.payment.dto.RefundRequestResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Customer endpoints to request a refund on a Completed payment and check it (FR-27). */
@RestController
@RequestMapping("/api/payments")
public class RefundRequestController {

  private final RefundRequestService refundRequests;

  public RefundRequestController(RefundRequestService refundRequests) {
    this.refundRequests = refundRequests;
  }

  /** Submits a refund request with a reason; a Support Employee must approve it. */
  @PostMapping("/{paymentId}/refund-requests")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(summary = "Request a refund of a completed payment")
  public RefundRequestResponse create(
      @AuthenticationPrincipal Jwt principal,
      @PathVariable UUID paymentId,
      @Valid @RequestBody CreateRefundRequestRequest request) {
    return refundRequests.create(userIdFrom(principal), paymentId, request.reason());
  }

  /** Lists the customer's refund requests for one payment, newest first. */
  @GetMapping("/{paymentId}/refund-requests")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(summary = "List refund requests for a payment")
  public List<RefundRequestResponse> list(
      @AuthenticationPrincipal Jwt principal, @PathVariable UUID paymentId) {
    return refundRequests.listForPayment(userIdFrom(principal), paymentId);
  }

  private static UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
