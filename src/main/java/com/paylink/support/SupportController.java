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
