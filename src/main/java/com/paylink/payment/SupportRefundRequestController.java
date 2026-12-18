package com.paylink.payment;

import com.paylink.exceptions.ErrorResponse;
import com.paylink.payment.dto.RefundRequestResponse;
import com.paylink.payment.dto.ReviewRefundRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Payments")
public class SupportRefundRequestController {

  private final RefundRequestService refundRequests;

  public SupportRefundRequestController(RefundRequestService refundRequests) {
    this.refundRequests = refundRequests;
  }

  /** Lists refund requests, optionally filtered by status (e.g. {@code ?status=PENDING}). */
  @GetMapping
  @Operation(
      operationId = "listSupportRefundRequests",
      summary = "List refund requests",
      description =
          "Lists customer refund requests oldest-first, optionally filtered by status "
              + "(SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Refund requests returned",
        content =
            @Content(
                mediaType = "application/json",
                array =
                    @ArraySchema(schema = @Schema(implementation = RefundRequestResponse.class)))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid status query parameter",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have SUPPORT role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public List<RefundRequestResponse> list(
      @Parameter(description = "Optional status filter", example = "PENDING")
          @RequestParam(required = false)
          RefundRequestStatus status) {
    return refundRequests.list(status);
  }

  /** Approves a pending request: refunds the payment and credits the customer's wallet. */
  @PostMapping("/{requestId}/approve")
  @Operation(
      operationId = "approveRefundRequest",
      summary = "Approve a refund request",
      description =
          "Approves a PENDING refund request, credits the total back to the customer's wallet, "
              + "and transitions the payment from COMPLETED to REFUNDED (SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Refund request approved and wallet credited",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RefundRequestResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Request not PENDING, payment not COMPLETED, or invalid note",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have SUPPORT role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Payment not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public RefundRequestResponse approve(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Refund request UUID",
              example = "4c2d5e10-8a11-4b21-9b1c-000000000001")
          @PathVariable
          UUID requestId,
      @Valid @RequestBody(required = false) ReviewRefundRequest review) {
    return refundRequests.approve(
        UUID.fromString(principal.getSubject()), requestId, review == null ? null : review.note());
  }

  /** Rejects a pending request; the payment stays Completed. */
  @PostMapping("/{requestId}/reject")
  @Operation(
      operationId = "rejectRefundRequest",
      summary = "Reject a refund request",
      description =
          "Rejects a PENDING refund request; the payment remains COMPLETED (SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Refund request rejected",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RefundRequestResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Request not PENDING or invalid note",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have SUPPORT role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public RefundRequestResponse reject(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Refund request UUID",
              example = "4c2d5e10-8a11-4b21-9b1c-000000000001")
          @PathVariable
          UUID requestId,
      @Valid @RequestBody(required = false) ReviewRefundRequest review) {
    return refundRequests.reject(
        UUID.fromString(principal.getSubject()), requestId, review == null ? null : review.note());
  }
}
