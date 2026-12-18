package com.paylink.wallet;

import com.paylink.account.User;
import com.paylink.exceptions.InsufficientFundsException;
import com.paylink.shared.money.Money;
import java.util.List;
import java.util.UUID;

/**
 * Public interface of the Accounts &amp; Wallet module. Everything outside this
 * package (payment processing, controllers) depends only on this interface.
 *
 * <p>All money amounts are exact decimals (EGP, 2 fraction digits). Balances are
 * always computed from ledger entries, never stored (FR-5).</p>
 */
public interface WalletService {

  /** Creates the wallet for a new user (users ||--|| wallets in the ERD). */
  Wallet createForUser(UUID userId);

  /** The wallet of a logged-in user; fails if registration did not create one. */
  Wallet walletOfUser(UUID userId);

  /** Credits the wallet's available balance (FR-4) and writes the ledger entry. */
  LedgerEntry topUp(UUID walletId, Money amount, String source);

  /** Spendable balance: AVAILABLE credits minus AVAILABLE debits (FR-3). */
  Money getAvailableBalance(UUID walletId);

  /** Reserved balance: HELD credits minus HELD debits (FR-3). */
  Money getHeldBalance(UUID walletId);

  /**
   * Moves amount from available to held for an in-flight payment (FR-12). Throws
   * {@link InsufficientFundsException} if the available balance is too low.
   */
  Hold holdFunds(UUID walletId, UUID paymentId, Money amount);

  /** Returns held money to available because the payment failed (FR-12). */
  void releaseHold(UUID holdId);

  /**
   * Completes a hold: the held money leaves the wallet to the biller (final charge).
   * The payment module records fee income and commission separately.
   */
  void convertHold(UUID holdId);

  /**
   * Records platform service-fee income as a {@link LedgerEntryType#FEE_INCOME}
   * ledger entry without altering any customer wallet balance.
   */
  LedgerEntry recordFeeIncome(UUID paymentId, Money fee, String description);

  /**
   * Credits an agent's commission to their wallet's available balance upon payment completion
   * (FR-17).
   */
  LedgerEntry creditCommission(UUID walletId, UUID paymentId, Money commission, String description);

  /**
   * Credits a completed payment's total back to the wallet's available balance as a
   * {@link LedgerEntryType#REFUND} entry (FR-27). Called when support approves a refund
   * request; the payment module records the state transition and audit row.
   */
  LedgerEntry refundPayment(UUID walletId, UUID paymentId, Money amount, String description);

  /** Resolves the hold identifier associated with {@code paymentId}. */
  UUID holdIdForPayment(UUID paymentId);

  /**
   * Newest-first transaction history of one wallet: every ledger entry of every
   * type and state, most recent first (FR-3).
   */
  List<LedgerEntry> history(UUID walletId);

  /**
   * Fails fast if the user is a staff role (ADMIN/SUPPORT): those accounts hold no
   * wallet by design (docs/user-model-design.md §2).
   */
  void requireWalletOwner(User user);
}
