package com.paylink.payment;

import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin endpoints to schedule, execute, and inspect UNKNOWN payment re-queries. */
@Hidden
@RestController
@RequestMapping("/api/admin/retries")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Payments")
public class RetryTestController {

  private final RetryScheduler retryScheduler;
  private final PaymentRepository payments;

  public RetryTestController(RetryScheduler retryScheduler, PaymentRepository payments) {
    this.retryScheduler = retryScheduler;
    this.payments = payments;
  }

  /** Schedules an initial retry attempt for an UNKNOWN payment. */
  @PostMapping("/{paymentId}/schedule")
  @Operation(
      summary = "Schedule retry for an UNKNOWN payment",
      description =
          "Plans the first re-query attempt if the payment is UNKNOWN with no prior schedule "
              + "(ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Retry schedule status returned",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RetryStatusResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Payment not found or invalid UUID",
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
        description = "Caller does not have ADMIN role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public RetryStatusResponse schedule(
      @Parameter(
              description = "Payment UUID",
              example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          @PathVariable
          UUID paymentId) {
    retryScheduler.schedulePayment(paymentId);
    return status(paymentId);
  }

  /** Runs one status re-query attempt immediately against the biller. */
  @PostMapping("/{paymentId}/run")
  @Operation(
      summary = "Run a status re-query immediately",
      description =
          "Executes a single status-only re-query command for an UNKNOWN payment (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Re-query attempt executed",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RetryActionResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Payment not found, attempt < 1, or invalid UUID",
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
        description = "Caller does not have ADMIN role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public RetryActionResponse run(
      @Parameter(
              description = "Payment UUID",
              example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          @PathVariable
          UUID paymentId,
      @Parameter(description = "1-based retry attempt number", example = "1")
          @RequestParam(defaultValue = "1")
          int attempt) {
    RetryCommand.Outcome outcome = retryScheduler.runNow(paymentId, attempt);
    return new RetryActionResponse(paymentId, attempt, outcome, status(paymentId));
  }

  /** Returns current payment state and retry schedule metadata. */
  @GetMapping("/{paymentId}")
  @Operation(
      summary = "Get payment retry status",
      description =
          "Returns current payment state, retryAttempts count, and nextRetryAt timestamp "
              + "(ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Payment retry status returned",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RetryStatusResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Payment not found or invalid UUID",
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
        description = "Caller does not have ADMIN role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public RetryStatusResponse status(
      @Parameter(
              description = "Payment UUID",
              example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          @PathVariable
          UUID paymentId) {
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

  /** Immediate re-query outcome plus updated payment retry status. */
  @Schema(description = "Outcome of an immediate retry command execution")
  public record RetryActionResponse(
      @Schema(description = "Payment UUID", example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          UUID paymentId,
      @Schema(description = "Attempt number executed", example = "1") int attempt,
      @Schema(description = "Command outcome", example = "CONFIRMED")
          RetryCommand.Outcome outcome,
      @Schema(description = "Updated payment retry state") RetryStatusResponse payment) {}

  /** Snapshot of a payment's state and retry schedule. */
  @Schema(description = "Payment retry schedule snapshot")
  public record RetryStatusResponse(
      @Schema(description = "Payment UUID", example = "7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          UUID paymentId,
      @Schema(
              description = "Payment reference code",
              example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          String referenceCode,
      @Schema(description = "Current payment state", example = "UNKNOWN") PaymentStatus state,
      @Schema(description = "Number of retry attempts already executed", example = "1")
          int retryAttempts,
      @Schema(
              description = "Next scheduled retry timestamp",
              example = "2026-12-18T12:05:00Z",
              nullable = true)
          Instant nextRetryAt,
      @Schema(description = "Last update timestamp", example = "2026-12-18T12:00:00Z")
          Instant updatedAt) {}
}
