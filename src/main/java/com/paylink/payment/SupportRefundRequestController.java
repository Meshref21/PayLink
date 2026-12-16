package com.paylink.payment;

import com.paylink.payment.dto.RefundRequestResponse;
import com.paylink.payment.dto.ReviewRefundRequest;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Support Employee endpoints to review and decide customer refund requests (FR-27). */
@RestController
@RequestMapping("/api/support/refund-requests")
@PreAuthorize("hasRole('SUPPORT')")
public class SupportRefundRequestController {

  private final RefundRequestService refundRequests;

  public SupportRefundRequestController(RefundRequestService refundRequests) {
    this.refundRequests = refundRequests;
  }

  /** Lists refund requests, optionally filtered by status (e.g. {@code ?status=PENDING}). */
  @GetMapping
  @Operation(summary = "List refund requests")
  public List<RefundRequestResponse> list(
      @RequestParam(required = false) RefundRequestStatus status) {
    return refundRequests.list(status);
  }

  /** Approves a pending request: refunds the payment and credits the customer's wallet. */
  @PostMapping("/{requestId}/approve")
  @Operation(summary = "Approve a refund request")
  public RefundRequestResponse approve(
      @AuthenticationPrincipal Jwt principal,
      @PathVariable UUID requestId,
      @Valid @RequestBody(required = false) ReviewRefundRequest review) {
    return refundRequests.approve(
        UUID.fromString(principal.getSubject()), requestId, review == null ? null : review.note());
  }

  /** Rejects a pending request; the payment stays Completed. */
  @PostMapping("/{requestId}/reject")
  @Operation(summary = "Reject a refund request")
  public RefundRequestResponse reject(
      @AuthenticationPrincipal Jwt principal,
      @PathVariable UUID requestId,
      @Valid @RequestBody(required = false) ReviewRefundRequest review) {
    return refundRequests.reject(
        UUID.fromString(principal.getSubject()), requestId, review == null ? null : review.note());
  }
}
