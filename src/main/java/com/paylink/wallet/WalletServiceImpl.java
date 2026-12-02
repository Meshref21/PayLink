package com.paylink.wallet;

import com.paylink.account.Role;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.paylink.exceptions.InsufficientFundsException;
import com.paylink.exceptions.WalletNotFoundException;
import com.paylink.exceptions.WalletNotPermittedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ledger-based implementation of {@link WalletService}. Every method runs in one
 * database transaction so a balance change and its ledger entry cannot diverge.
 *
 * <p>Concurrency (pessimistic wallet-row locking, hard case 4) is hardened in week 2
 * (plan task W2.6); the balance re-check inside {@link #holdFunds} is the invariant
 * that locking will guard.</p>
 *
 * <p>Audit integration point: once Pair 1's AuditRecorder exists, topUp/release/
 * convert should write one audit row each (FR-25) — the hook goes next to each
 * ledger save.</p>
 */
@Service
public class WalletServiceImpl implements WalletService {

  private static final String DEFAULT_CURRENCY = "EGP";

  private final WalletRepository wallets;
  private final LedgerEntryRepository ledger;
  private final HoldRepository holds;
  private final UserRepository users;

  public WalletServiceImpl(
      WalletRepository wallets,
      LedgerEntryRepository ledger,
      HoldRepository holds,
      UserRepository users) {
    this.wallets = wallets;
    this.ledger = ledger;
    this.holds = holds;
    this.users = users;
  }

  @Override
  @Transactional
  public Wallet createForUser(UUID userId) {
    Wallet wallet = new Wallet();
    // Lazy reference: no SELECT, just a handle for the FK (the user was just created).
    wallet.setUser(users.getReferenceById(userId));
    wallet.setCurrency(DEFAULT_CURRENCY);
    wallet.setStatus(WalletStatus.ACTIVE);
    return wallets.save(wallet);
  }

  @Override
  @Transactional(readOnly = true)
  public Wallet walletOfUser(UUID userId) {
    return wallets
        .findByUser_Id(userId)
        .orElseThrow(
            () -> new WalletNotFoundException("No wallet for user " + userId));
  }

  @Override
  @Transactional
  public LedgerEntry topUp(UUID walletId, BigDecimal amount, String source) {
    requirePositive(amount);
    Wallet wallet = getWallet(walletId);
    LedgerEntry entry =
        newEntry(
            wallet,
            null,
            null,
            LedgerEntryType.TOP_UP,
            BalanceBucket.AVAILABLE,
            EntryDirection.CREDIT,
            amount,
            "Top-up via " + source);
    return ledger.save(entry);
  }

  @Override
  @Transactional(readOnly = true)
  public BigDecimal getAvailableBalance(UUID walletId) {
    getWallet(walletId);
    return balanceOf(walletId, BalanceBucket.AVAILABLE);
  }

  @Override
  @Transactional(readOnly = true)
  public BigDecimal getHeldBalance(UUID walletId) {
    getWallet(walletId);
    return balanceOf(walletId, BalanceBucket.HELD);
  }

  @Override
  @Transactional
  public Hold holdFunds(UUID walletId, UUID paymentId, BigDecimal amount) {
    requirePositive(amount);
    Wallet wallet = getWallet(walletId);
    BigDecimal available = balanceOf(wallet.getId(), BalanceBucket.AVAILABLE);
    if (available.compareTo(amount) < 0) {
      throw new InsufficientFundsException(
          "Available balance " + available + " is less than requested hold " + amount);
    }
    Hold hold = new Hold();
    hold.setWallet(wallet);
    hold.setPaymentId(paymentId);
    hold.setAmount(amount);
    hold.setCurrency(wallet.getCurrency());
    hold.setStatus(HoldStatus.ACTIVE);
    // Placeholder policy until the team decides: holds stay valid for 1 hour.
    hold.setExpiresAt(Instant.now().plus(java.time.Duration.ofHours(1)));
    hold = holds.save(hold);

    ledger.save(
        newEntry(
            wallet,
            hold,
            paymentId,
            LedgerEntryType.HOLD_PLACED,
            BalanceBucket.AVAILABLE,
            EntryDirection.DEBIT,
            amount,
            "Hold for payment " + paymentId));
    ledger.save(
        newEntry(
            wallet,
            hold,
            paymentId,
            LedgerEntryType.HOLD_PLACED,
            BalanceBucket.HELD,
            EntryDirection.CREDIT,
            amount,
            "Hold for payment " + paymentId));
    return hold;
  }

  @Override
  @Transactional
  public void releaseHold(UUID holdId) {
    Hold hold = requireActiveHold(holdId);
    ledger.save(
        newEntry(
            hold.getWallet(),
            hold,
            hold.getPaymentId(),
            LedgerEntryType.HOLD_RELEASED,
            BalanceBucket.HELD,
            EntryDirection.DEBIT,
            hold.getAmount(),
            "Hold released for payment " + hold.getPaymentId()));
    ledger.save(
        newEntry(
            hold.getWallet(),
            hold,
            hold.getPaymentId(),
            LedgerEntryType.HOLD_RELEASED,
            BalanceBucket.AVAILABLE,
            EntryDirection.CREDIT,
            hold.getAmount(),
            "Hold released for payment " + hold.getPaymentId()));
    hold.setStatus(HoldStatus.RELEASED);
    hold.setResolvedAt(Instant.now());
    holds.save(hold);
  }

  @Override
  @Transactional
  public void convertHold(UUID holdId) {
    Hold hold = requireActiveHold(holdId);

    ledger.save(
        newEntry(
            hold.getWallet(),
            hold,
            hold.getPaymentId(),
            LedgerEntryType.HOLD_CONVERTED,
            BalanceBucket.HELD,
            EntryDirection.DEBIT,
            hold.getAmount(),
            "Hold converted to final charge for payment " + hold.getPaymentId()));
    hold.setStatus(HoldStatus.CONVERTED);
    hold.setResolvedAt(Instant.now());
    holds.save(hold);
  }

  @Override
  public void requireWalletOwner(User user) {
    if (user.getRole() == Role.ADMIN || user.getRole() == Role.SUPPORT) {
      throw new WalletNotPermittedException(
          user.getRole() + " accounts hold no wallet by design (docs/user-model-design.md §2)");
    }
  }

  private Wallet getWallet(UUID walletId) {
    return wallets
        .findById(walletId)
        .orElseThrow(() -> new WalletNotFoundException("Wallet " + walletId + " not found"));
  }

  private BigDecimal balanceOf(UUID walletId, BalanceBucket bucket) {
    BigDecimal credits = ledger.sumAmount(walletId, bucket, EntryDirection.CREDIT);
    BigDecimal debits = ledger.sumAmount(walletId, bucket, EntryDirection.DEBIT);
    return credits.subtract(debits);
  }

  private Hold requireActiveHold(UUID holdId) {
    Hold hold =
        holds
            .findById(holdId)
            .orElseThrow(() -> new WalletNotFoundException("Hold " + holdId + " not found"));
    if (hold.getStatus() != HoldStatus.ACTIVE) {
      throw new IllegalStateException(
          "Hold " + holdId + " is " + hold.getStatus() + " and cannot change again");
    }
    return hold;
  }

  private void requirePositive(BigDecimal amount) {
    if (amount == null || amount.signum() <= 0) {
      throw new IllegalArgumentException("Amount must be positive, got " + amount);
    }
  }

  private LedgerEntry newEntry(
      Wallet wallet,
      Hold hold,
      UUID paymentId,
      LedgerEntryType type,
      BalanceBucket bucket,
      EntryDirection direction,
      BigDecimal amount,
      String description) {
    LedgerEntry entry = new LedgerEntry();
    entry.setWallet(wallet);
    entry.setHold(hold);
    entry.setPaymentId(paymentId);
    entry.setEntryType(type);
    entry.setBalanceBucket(bucket);
    entry.setDirection(direction);
    entry.setAmount(amount);
    entry.setCurrency(wallet.getCurrency());
    entry.setReferenceCode("LE-" + UUID.randomUUID());
    entry.setDescription(description);
    return entry;
  }
}
