package com.paylink.support;

import com.paylink.support.dto.AccountStatusResponse;
import com.paylink.support.dto.PaymentHistoryResponse;
import com.paylink.support.dto.SupportActionRequest;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
@PreAuthorize("hasRole('SUPPORT')")
public class SupportController {

  private final SupportService supportService;

  public SupportController(SupportService supportService) {
    this.supportService = supportService;
  }

  @GetMapping("/payments/{referenceCode}")
  @Operation(summary = "Search payment reference and view its history")
  public PaymentHistoryResponse paymentHistory(
      @AuthenticationPrincipal Jwt principal, @PathVariable String referenceCode) {
    return supportService.paymentHistory(userIdFrom(principal), referenceCode);
  }

  /** FR-21 helper: resolves a customer or agent account by phone for block/unblock. */
  @GetMapping("/accounts/by-phone/{phoneNumber}")
  @Operation(summary = "Look up a customer or agent account by phone number (FR-21)")
  public AccountLookupResponse lookupByPhone(@PathVariable String phoneNumber) {
    return supportService.lookupByPhoneNumber(phoneNumber)
        .map(user -> new AccountLookupResponse(
            user.getId(), user.getFullName(), user.getPhoneNumber(),
            user.getRole().name(), user.getStatus().name()))
        .orElseThrow(() -> new ResponseStatusException(
            HttpStatus.NOT_FOUND, "No account with phone number " + phoneNumber));
  }

  /** Response describing an account for the support console. */
  public record AccountLookupResponse(
          UUID accountId, String fullName, String phoneNumber, String role,
          String accountStatus) {
  }

  @PostMapping("/accounts/{accountId}/block")
  @ResponseStatus(HttpStatus.OK)
  @Operation(summary = "Block a customer or agent account")
  public AccountStatusResponse block(
      @AuthenticationPrincipal Jwt principal,
      @PathVariable UUID accountId,
      @Valid @RequestBody SupportActionRequest request) {
    return supportService.block(userIdFrom(principal), accountId, request.reason());
  }

  @PostMapping("/accounts/{accountId}/unblock")
  @ResponseStatus(HttpStatus.OK)
  @Operation(summary = "Unblock a customer or agent account")
  public AccountStatusResponse unblock(
      @AuthenticationPrincipal Jwt principal,
      @PathVariable UUID accountId,
      @Valid @RequestBody SupportActionRequest request) {
    return supportService.unblock(userIdFrom(principal), accountId, request.reason());
  }

  private static UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
