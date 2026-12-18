package com.paylink.wallet;

import com.paylink.account.AccountStatusGuard;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.exceptions.ErrorResponse;
import com.paylink.payment.PaymentRepository;
import com.paylink.shared.money.Money;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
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

/**
 * Wallet endpoints for the logged-in user (FR-3, FR-4). Authentication is a signed
 * JWT from /auth/login sent as the {@code Authorization: Bearer} header; the resource
 * server validates it and binds the principal here.
 */
@RestController
@RequestMapping("/wallet")
@Tag(name = "Accounts and Wallet")
public class WalletController {

  private final WalletService walletService;
  private final AccountStatusGuard accountStatusGuard;
  private final PaymentRepository payments;
  private final BillerRepository billers;

  public WalletController(
      WalletService walletService,
      AccountStatusGuard accountStatusGuard,
      PaymentRepository payments,
      BillerRepository billers) {
    this.walletService = walletService;
    this.accountStatusGuard = accountStatusGuard;
    this.payments = payments;
    this.billers = billers;
  }

  /** Returns the authenticated user's available and held EGP balances. */
  @GetMapping("/balance")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(
      summary = "Get wallet balance",
      description =
          "Returns available and held EGP balances derived from the ledger (CUSTOMER/AGENT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Wallet balance retrieved",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BalanceResponse.class))),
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
        description = "Wallet not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public BalanceResponse balance(@AuthenticationPrincipal Jwt principal) {
    Wallet wallet = walletService.walletOfUser(userIdFrom(principal));
    return new BalanceResponse(
        walletService.getAvailableBalance(wallet.getId()).amount(),
        walletService.getHeldBalance(wallet.getId()).amount(),
        wallet.getCurrency());
  }

  /** Credits the authenticated user's wallet with a positive EGP top-up amount. */
  @PostMapping("/topup")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
  @Operation(
      summary = "Top up wallet balance",
      description =
          "Credits a positive EGP amount to the caller's available balance via a TOP_UP ledger "
              + "entry. Blocked accounts are rejected.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Wallet topped up",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = TopUpResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Non-positive amount or blocked account",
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
        description = "Wallet not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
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
  @Operation(
      summary = "List wallet transactions",
      description =
          "Returns newest-first ledger transaction history for the caller's wallet "
              + "(CUSTOMER/AGENT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Wallet transactions returned",
        content =
            @Content(
                mediaType = "application/json",
                array =
                    @ArraySchema(
                        schema = @Schema(implementation = WalletTransactionResponse.class)))),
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
        description = "Wallet not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public List<WalletTransactionResponse> transactions(@AuthenticationPrincipal Jwt principal) {
    Wallet wallet = walletService.walletOfUser(userIdFrom(principal));
    return walletService.history(wallet.getId()).stream()
        .map(this::toResponse)
        .toList();
  }

  private WalletTransactionResponse toResponse(LedgerEntry entry) {
    return new WalletTransactionResponse(
        entry.getCreatedAt(),
        entry.getEntryType().name(),
        entry.getBalanceBucket().name(),
        entry.getDirection().name(),
        entry.getAmount(),
        entry.getCurrency(),
        entry.getReferenceCode(),
        billerNameFor(entry),
        entry.getDescription());
  }

  /** The biller a payment-related entry went to; null for top-ups (FR-3). */
  private String billerNameFor(LedgerEntry entry) {
    if (entry.getPaymentId() == null) {
      return null;
    }
    return payments.findById(entry.getPaymentId())
        .map(payment -> payment.getBiller())
        .map(biller -> billers.findById(biller.getId()).map(Biller::getName).orElse(null))
        .orElse(null);
  }

  private UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
}
