package com.paylink.wallet;

import com.paylink.account.SessionStore;
import com.paylink.dto.BalanceResponse;
import com.paylink.dto.TopUpRequest;
import com.paylink.dto.TopUpResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Wallet endpoints for the logged-in user (FR-3, FR-4). Authentication is a
 * session token from /auth/login sent as the X-Auth-Token header.
 */
@RestController
@RequestMapping("/wallet")
public class WalletController {

  private final WalletService walletService;
  private final SessionStore sessions;

  public WalletController(WalletService walletService, SessionStore sessions) {
    this.walletService = walletService;
    this.sessions = sessions;
  }

  @GetMapping("/balance")
  public BalanceResponse balance(@RequestHeader("X-Auth-Token") UUID token) {
    Wallet wallet = walletService.walletOfUser(requireUserId(token));
    return new BalanceResponse(
        walletService.getAvailableBalance(wallet.getId()),
        walletService.getHeldBalance(wallet.getId()),
        wallet.getCurrency());
  }

  @PostMapping("/topup")
  @ResponseStatus(HttpStatus.CREATED)
  public TopUpResponse topUp(
      @RequestHeader("X-Auth-Token") UUID token, @RequestBody TopUpRequest request) {
    Wallet wallet = walletService.walletOfUser(requireUserId(token));
    LedgerEntry entry = walletService.topUp(wallet.getId(), request.amount(), request.source());
    return new TopUpResponse(
        entry.getReferenceCode(),
        entry.getAmount(),
        walletService.getAvailableBalance(wallet.getId()));
  }

  private UUID requireUserId(UUID token) {
    UUID userId = sessions.resolve(token);
    if (userId == null) {
      throw new InvalidSessionException("Session token is missing or unknown — log in first");
    }
    return userId;
  }
}
