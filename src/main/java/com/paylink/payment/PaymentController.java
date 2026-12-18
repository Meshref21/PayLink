package com.paylink.payment;

import com.paylink.exceptions.ErrorResponse;
import com.paylink.payment.dto.BillInquiryRequest;
import com.paylink.payment.dto.BillInquiryResponse;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Payments")
public class PaymentController {

  private final PaymentOrchestrator orchestrator;

  /** Creates the controller backed by {@link PaymentOrchestrator}. */
  public PaymentController(PaymentOrchestrator orchestrator) {
    this.orchestrator = orchestrator;
  }

  /** Queries the biller for the amount due, fee, and total before paying (FR-8). */
  @PostMapping("/inquire")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(
      summary = "Inquire bill amount, service fee, and total",
      description =
          "Queries the external biller for bill amount due (or uses requested top-up amount), "
              + "computes the EGP service fee, and returns the total before payment.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Inquiry succeeded",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BillInquiryResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description =
            "Invalid/missing input fields, blocked account, biller unavailable, or bill already "
                + "paid",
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
        description = "Caller role is not CUSTOMER or AGENT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Service or biller not found or inactive",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public BillInquiryResponse inquire(
      @AuthenticationPrincipal Jwt principal,
      @Valid @RequestBody BillInquiryRequest request) {
    return orchestrator.inquireBill(userIdFrom(principal), request);
  }

  /** Pays a bill from the authenticated user's wallet (FR-9, FR-12). */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(
      summary = "Pay a bill from wallet",
      description =
          "Executes a bill payment from the caller's EGP wallet with fraud/limit checks "
              + "(min 5.00 EGP, max 10000.00 EGP; daily limit 5000.00 BASIC / 30000.00 VERIFIED; "
              + "velocity max 5 payments per 60s), wallet hold placement, and biller execution. "
              + "Repeating the same Idempotency-Key with the same payload returns the original "
              + "result without a second charge; reusing it with a different payload or while "
              + "in-flight returns 409. If the biller times out (>10s), returns HTTP 201 with "
              + "state=UNKNOWN and message=\"Payment is being processed\" (hold stays active).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description =
            "Payment processed (returns COMPLETED, SENT_TO_BILLER for async top-ups, "
                + "REFUNDED if biller refused, or UNKNOWN with \"Payment is being processed\" "
                + "on timeout; idempotent replays return the original result)",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = PaymentResponse.class),
                examples = {
                  @ExampleObject(
                      name = "Completed payment",
                      value =
                          "{\"paymentId\":\"7d9c2a44-5b1f-4c72-9c3d-1234567890ab\","
                              + "\"referenceCode\":\"PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab\","
                              + "\"billerCode\":\"ELECTROCO\",\"serviceType\":\"ELECTRICITY\","
                              + "\"amount\":\"250.50\",\"fee\":\"2.50\",\"total\":\"253.00\","
                              + "\"currency\":\"EGP\",\"state\":\"COMPLETED\","
                              + "\"createdAt\":\"2026-12-18T12:00:00Z\"}"),
                  @ExampleObject(
                      name = "Biller timeout (Unknown)",
                      value =
                          "{\"paymentId\":\"8e1d3b55-6c2a-4d83-9d4e-1234567890cd\","
                              + "\"referenceCode\":\"PAY-8e1d3b55-6c2a-4d83-9d4e-1234567890cd\","
                              + "\"billerCode\":\"TOPUP_NET\",\"serviceType\":\"MOBILE_TOPUP\","
                              + "\"amount\":\"50.00\",\"fee\":\"1.00\",\"total\":\"51.00\","
                              + "\"currency\":\"EGP\",\"state\":\"UNKNOWN\","
                              + "\"createdAt\":\"2026-12-18T12:01:00Z\","
                              + "\"message\":\"Payment is being processed\"}")
                })),
    @ApiResponse(
        responseCode = "400",
        description =
            "Validation error, invalid input fields, fraud/limit check rejection "
                + "(min 5.00 / max 10000.00 EGP, daily limit, velocity), or amount mismatch",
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
        description = "Caller role is not CUSTOMER or AGENT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Service, biller, or wallet not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "409",
        description =
            "Idempotency-Key conflict (reused with different parameters or request still in "
                + "progress)",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "422",
        description = "Insufficient available wallet balance",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public PaymentResponse pay(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              in = ParameterIn.HEADER,
              name = "Idempotency-Key",
              required = true,
              description =
                  "Unique client key guaranteeing at-most-once execution for identical payloads "
                      + "(if omitted, the server generates an internal non-replayable key).",
              example = "pay-1234567890-001")
          @RequestHeader(value = "Idempotency-Key", required = false)
          String idempotencyKey,
      @Valid @RequestBody CreatePaymentRequest request) {
    return orchestrator.payBill(userIdFrom(principal), request, idempotencyKey);
  }

  private static UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
