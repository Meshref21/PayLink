package com.paylink.support;

import com.paylink.exceptions.ErrorResponse;
import com.paylink.support.dto.AccountStatusResponse;
import com.paylink.support.dto.PaymentHistoryResponse;
import com.paylink.support.dto.SupportActionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Support Employee endpoints for payment lookup and account moderation. */
@RestController
@RequestMapping("/api/support")
@PreAuthorize("hasRole('SUPPORT')")
public class SupportController {

  private final SupportService supportService;

  public SupportController(SupportService supportService) {
    this.supportService = supportService;
  }

  /** Looks up a payment by reference code and returns its chronological history. */
  @GetMapping("/payments/{referenceCode}")
  @Tag(name = "Payments")
  @Operation(
      summary = "Search payment reference and view its history",
      description =
          "Returns payment details plus chronological status transitions, ledger movements, "
              + "notifications, and audit events (SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Payment history returned",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = PaymentHistoryResponse.class))),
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
        description = "Payment reference not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public PaymentHistoryResponse paymentHistory(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Payment reference code",
              example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
          @PathVariable
          String referenceCode) {
    return supportService.paymentHistory(userIdFrom(principal), referenceCode);
  }

  /** FR-21 helper: resolves a customer or agent account by phone for block/unblock. */
  @GetMapping("/accounts/by-phone/{phoneNumber}")
  @Tag(name = "Accounts and Wallet")
  @Operation(
      summary = "Look up a customer or agent account by phone number",
      description = "Resolves a customer or agent account by phone number (SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Account found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AccountLookupResponse.class))),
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
        description = "No account with phone number",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public AccountLookupResponse lookupByPhone(
      @Parameter(description = "Registered phone number", example = "01000000000")
          @PathVariable
          String phoneNumber) {
    return supportService.lookupByPhoneNumber(phoneNumber)
        .map(user -> new AccountLookupResponse(
            user.getId(), user.getFullName(), user.getPhoneNumber(),
            user.getRole().name(), user.getStatus().name()))
        .orElseThrow(() -> new ResponseStatusException(
            HttpStatus.NOT_FOUND, "No account with phone number " + phoneNumber));
  }

  /** Response describing an account for the support console. */
  @Schema(description = "Support account lookup details")
  public record AccountLookupResponse(
      @Schema(description = "Account UUID", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          UUID accountId,
      @Schema(description = "Full name", example = "Test Customer") String fullName,
      @Schema(description = "Phone number", example = "01000000000") String phoneNumber,
      @Schema(description = "Account role", example = "CUSTOMER") String role,
      @Schema(description = "Account status", example = "ACTIVE") String accountStatus) {}

  /** Blocks a customer or agent account with a recorded audit reason. */
  @PostMapping("/accounts/{accountId}/block")
  @ResponseStatus(HttpStatus.OK)
  @Tag(name = "Accounts and Wallet")
  @Operation(
      summary = "Block a customer or agent account",
      description =
          "Sets a customer or agent account status to BLOCKED and writes an audit entry "
              + "(SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Account blocked",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AccountStatusResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Blank/overlong reason or invalid account UUID",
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
        description = "Caller lacks SUPPORT role or target account is ADMIN/SUPPORT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Target account not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public AccountStatusResponse block(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Customer or agent account UUID",
              example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          @PathVariable
          UUID accountId,
      @Valid @RequestBody SupportActionRequest request) {
    return supportService.block(userIdFrom(principal), accountId, request.reason());
  }

  /** Unblocks a customer or agent account with a recorded audit reason. */
  @PostMapping("/accounts/{accountId}/unblock")
  @ResponseStatus(HttpStatus.OK)
  @Tag(name = "Accounts and Wallet")
  @Operation(
      summary = "Unblock a customer or agent account",
      description =
          "Restores a customer or agent account status to ACTIVE and writes an audit entry "
              + "(SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Account unblocked",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AccountStatusResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Blank/overlong reason or invalid account UUID",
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
        description = "Caller lacks SUPPORT role or target account is ADMIN/SUPPORT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Target account not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public AccountStatusResponse unblock(
      @AuthenticationPrincipal Jwt principal,
      @Parameter(
              description = "Customer or agent account UUID",
              example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          @PathVariable
          UUID accountId,
      @Valid @RequestBody SupportActionRequest request) {
    return supportService.unblock(userIdFrom(principal), accountId, request.reason());
  }

  private static UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
