package com.paylink.payment;

import com.paylink.exceptions.ErrorResponse;
import com.paylink.payment.dto.CreateRefundRequestRequest;
import com.paylink.payment.dto.RefundRequestResponse;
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
@Tag(name = "Payments")
public class RefundRequestController {

  private final RefundRequestService refundRequests;

  public RefundRequestController(RefundRequestService refundRequests) {
    this.refundRequests = refundRequests;
  }

  /** Submits a refund request with a reason; a Support Employee must approve it. */
  @PostMapping("/{paymentId}/refund-requests")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(
      operationId = "createPaymentRefundRequest",
      summary = "Request a refund of a completed payment",
      description =
          "Creates a PENDING refund request on a COMPLETED payment owned by the caller. "
              + "A Support Employee must approve it before funds return to the wallet.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Refund request created",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RefundRequestResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "Invalid reason, payment not in COMPLETED state, or pending request already exists",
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
        description = "Caller role not permitted or payment belongs to another user",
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
  public RefundRequestResponse create(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Payment UUID",
              example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          @PathVariable
          UUID paymentId,
      @Valid @RequestBody CreateRefundRequestRequest request) {
    return refundRequests.create(userIdFrom(principal), paymentId, request.reason());
  }

  /** Lists the customer's refund requests for one payment, newest first. */
  @GetMapping("/{paymentId}/refund-requests")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(
      operationId = "listPaymentRefundRequests",
      summary = "List refund requests for a payment",
      description = "Returns the caller's refund requests for a payment, newest first.")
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
        description = "Invalid payment UUID",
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
        description = "Caller role not permitted or payment belongs to another user",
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
  public List<RefundRequestResponse> list(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Payment UUID",
              example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          @PathVariable
          UUID paymentId) {
    return refundRequests.listForPayment(userIdFrom(principal), paymentId);
  }

  private static UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
