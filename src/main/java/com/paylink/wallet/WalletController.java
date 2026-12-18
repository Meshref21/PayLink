package com.paylink.wallet;

import com.paylink.account.AccountStatusGuard;
import com.paylink.shared.money.Money;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

/**
 * Wallet endpoints for the logged-in user (FR-3, FR-4). Authentication is a signed
 * JWT from /auth/login sent as the {@code Authorization: Bearer} header; the resource
 * server validates it and binds the principal here.
 */
@RestController
@RequestMapping("/wallet")
public class WalletController {

  private final WalletService walletService;
  private final AccountStatusGuard accountStatusGuard;

  public WalletController(
      WalletService walletService, AccountStatusGuard accountStatusGuard) {
    this.walletService = walletService;
    this.accountStatusGuard = accountStatusGuard;
  }

  @GetMapping("/balance")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  public BalanceResponse balance(@AuthenticationPrincipal Jwt principal) {
    Wallet wallet = walletService.walletOfUser(userIdFrom(principal));
    return new BalanceResponse(
        walletService.getAvailableBalance(wallet.getId()).amount(),
        walletService.getHeldBalance(wallet.getId()).amount(),
        wallet.getCurrency());
  }

  @PostMapping("/topup")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  public TopUpResponse topUp(
      @AuthenticationPrincipal Jwt principal, @RequestBody TopUpRequest request) {
    UUID userId = userIdFrom(principal);
    accountStatusGuard.requireActive(userId);
    Wallet wallet = walletService.walletOfUser(userId);
    Money amount = Money.of(request.amount(), wallet.getCurrency());
    LedgerEntry entry = walletService.topUp(wallet.getId(), amount, request.source());
    return new TopUpResponse(
        entry.getReferenceCode(),
        entry.getAmount(),
        walletService.getAvailableBalance(wallet.getId()).amount());
  }

  /** Newest-first transaction history of the logged-in user's wallet (FR-3). */
  @GetMapping("/transactions")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  public List<WalletTransactionResponse> transactions(@AuthenticationPrincipal Jwt principal) {
    Wallet wallet = walletService.walletOfUser(userIdFrom(principal));
    return walletService.history(wallet.getId()).stream()
        .map(WalletController::toResponse)
        .toList();
  }

  private static WalletTransactionResponse toResponse(LedgerEntry entry) {
    return new WalletTransactionResponse(
        entry.getCreatedAt(),
        entry.getEntryType().name(),
        entry.getBalanceBucket().name(),
        entry.getDirection().name(),
        entry.getAmount(),
        entry.getCurrency(),
        entry.getReferenceCode(),
        entry.getDescription());
  }

  private UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
