package com.paylink.wallet;

import com.paylink.account.Role;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.exceptions.InsufficientFundsException;
import com.paylink.exceptions.WalletNotFoundException;
import com.paylink.exceptions.WalletNotPermittedException;
import com.paylink.shared.money.Money;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ledger-based implementation of {@link WalletService}. Every method runs in one
 * database transaction so a balance change and its ledger entry cannot diverge.
 *
 * <p>Hold placement and resolution lock the wallet row before reading or changing
 * holds and ledger entries, serializing concurrent balance changes and resolutions.</p>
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
  private final EntityManager entityManager;

  public WalletServiceImpl(
      WalletRepository wallets,
      LedgerEntryRepository ledger,
      HoldRepository holds,
      UserRepository users,
      EntityManager entityManager) {
    this.wallets = wallets;
    this.ledger = ledger;
    this.holds = holds;
    this.users = users;
    this.entityManager = entityManager;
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
  public LedgerEntry topUp(UUID walletId, Money amount, String source) {
    requirePositive(amount);
    Wallet wallet = getWallet(walletId);
    requireWalletCurrency(wallet, amount);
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
  public Money getAvailableBalance(UUID walletId) {
    Wallet wallet = getWallet(walletId);
    return balanceOf(wallet, BalanceBucket.AVAILABLE);
  }

  @Override
  @Transactional(readOnly = true)
  public Money getHeldBalance(UUID walletId) {
    Wallet wallet = getWallet(walletId);
    return balanceOf(wallet, BalanceBucket.HELD);
  }

  @Override
  @Transactional
  public Hold holdFunds(UUID walletId, UUID paymentId, Money amount) {
    requirePositive(amount);
    Wallet wallet = getWalletForUpdate(walletId);
    requireWalletCurrency(wallet, amount);
    Money available = balanceOf(wallet, BalanceBucket.AVAILABLE);
    if (!available.isGreaterThanOrEqual(amount)) {
      throw new InsufficientFundsException(
          "Available balance " + available + " is less than requested hold " + amount);
    }
    Hold hold = new Hold();
    hold.setWallet(wallet);
    hold.setPaymentId(paymentId);
    hold.setAmount(amount.amount());
    hold.setCurrency(amount.currency());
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
    Wallet wallet = lockWalletForHold(holdId);
    Hold hold = getHold(holdId);
    if (hold.getStatus() != HoldStatus.ACTIVE) {
      return;
    }
    ledger.save(
        newEntry(
            wallet,
            hold,
            hold.getPaymentId(),
            LedgerEntryType.HOLD_RELEASED,
            BalanceBucket.HELD,
            EntryDirection.DEBIT,
            holdMoney(hold),
            "Hold released for payment " + hold.getPaymentId()));
    ledger.save(
        newEntry(
            wallet,
            hold,
            hold.getPaymentId(),
            LedgerEntryType.HOLD_RELEASED,
            BalanceBucket.AVAILABLE,
            EntryDirection.CREDIT,
            holdMoney(hold),
            "Hold released for payment " + hold.getPaymentId()));
    hold.setStatus(HoldStatus.RELEASED);
    hold.setResolvedAt(Instant.now());
    holds.save(hold);
  }

  @Override
  @Transactional
  public void convertHold(UUID holdId) {
    Wallet wallet = lockWalletForHold(holdId);
    Hold hold = getHold(holdId);
    if (hold.getStatus() != HoldStatus.ACTIVE) {
      return;
    }

    ledger.save(
        newEntry(
            wallet,
            hold,
            hold.getPaymentId(),
            LedgerEntryType.HOLD_CONVERTED,
            BalanceBucket.HELD,
            EntryDirection.DEBIT,
            holdMoney(hold),
            "Hold converted to final charge for payment " + hold.getPaymentId()));
    hold.setStatus(HoldStatus.CONVERTED);
    hold.setResolvedAt(Instant.now());
    holds.save(hold);
  }

  @Override
  @Transactional
  public LedgerEntry recordFeeIncome(UUID paymentId, Money fee, String description) {
    if (fee == null || fee.isNegative()) {
      throw new IllegalArgumentException("Fee must be non-negative, got " + fee);
    }
    if (fee.isZero()) {
      return null;
    }
    return ledger.save(
        newEntry(
            null,
            null,
            paymentId,
            LedgerEntryType.FEE_INCOME,
            BalanceBucket.AVAILABLE,
            EntryDirection.CREDIT,
            fee,
            description));
  }

  @Override
  @Transactional
  public LedgerEntry creditCommission(
      UUID walletId, UUID paymentId, Money commission, String description) {
    requirePositive(commission);
    Wallet wallet = getWallet(walletId);
    requireWalletCurrency(wallet, commission);
    return ledger.save(
        newEntry(
            wallet,
            null,
            paymentId,
            LedgerEntryType.COMMISSION,
            BalanceBucket.AVAILABLE,
            EntryDirection.CREDIT,
            commission,
            description));
  }

  @Override
  @Transactional
  public LedgerEntry refundPayment(
      UUID walletId, UUID paymentId, Money amount, String description) {
    requirePositive(amount);
    Wallet wallet = getWalletForUpdate(walletId);
    requireWalletCurrency(wallet, amount);
    return ledger.save(
        newEntry(
            wallet,
            null,
            paymentId,
            LedgerEntryType.REFUND,
            BalanceBucket.AVAILABLE,
            EntryDirection.CREDIT,
            amount,
            description));
  }

  @Override
  @Transactional(readOnly = true)
  public UUID holdIdForPayment(UUID paymentId) {
    return holds
        .findByPaymentId(paymentId)
        .orElseThrow(() -> new WalletNotFoundException("Hold for payment " + paymentId + " not found"))
        .getId();
  }

  @Override
  @Transactional(readOnly = true)
  public List<LedgerEntry> history(UUID walletId) {
    return ledger.findByWalletIdOrderByCreatedAtDescIdDesc(walletId);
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

  private Wallet getWalletForUpdate(UUID walletId) {
    return wallets
        .findByIdForUpdate(walletId)
        .orElseThrow(() -> new WalletNotFoundException("Wallet " + walletId + " not found"));
  }

  private Wallet lockWalletForHold(UUID holdId) {
    UUID walletId =
        holds
            .findWalletIdById(holdId)
            .orElseThrow(() -> new WalletNotFoundException("Hold " + holdId + " not found"));
    return getWalletForUpdate(walletId);
  }

  private Hold getHold(UUID holdId) {
    Hold hold =
        holds
            .findById(holdId)
            .orElseThrow(() -> new WalletNotFoundException("Hold " + holdId + " not found"));
    if (hold.getStatus() == HoldStatus.ACTIVE) {
      // A terminal status may be an unflushed resolution in this transaction.
      entityManager.refresh(hold);
    }
    return hold;
  }

  private Money balanceOf(Wallet wallet, BalanceBucket bucket) {
    UUID walletId = wallet.getId();
    Money credits =
        Money.of(ledger.sumAmount(walletId, bucket, EntryDirection.CREDIT), wallet.getCurrency());
    Money debits =
        Money.of(ledger.sumAmount(walletId, bucket, EntryDirection.DEBIT), wallet.getCurrency());
    return credits.subtract(debits);
  }

  private Money holdMoney(Hold hold) {
    return Money.of(hold.getAmount(), hold.getCurrency());
  }

  private void requirePositive(Money amount) {
    if (amount == null || !amount.isPositive()) {
      throw new IllegalArgumentException("Amount must be positive, got " + amount);
    }
  }

  private void requireWalletCurrency(Wallet wallet, Money amount) {
    if (!wallet.getCurrency().equals(amount.currency())) {
      throw new IllegalArgumentException(
          "Wallet currency " + wallet.getCurrency() + " does not match amount currency "
              + amount.currency());
    }
  }

  private LedgerEntry newEntry(
      Wallet wallet,
      Hold hold,
      UUID paymentId,
      LedgerEntryType type,
      BalanceBucket bucket,
      EntryDirection direction,
      Money amount,
      String description) {
    LedgerEntry entry = new LedgerEntry();
    entry.setWallet(wallet);
    entry.setHold(hold);
    entry.setPaymentId(paymentId);
    entry.setEntryType(type);
    entry.setBalanceBucket(bucket);
    entry.setDirection(direction);
    entry.setAmount(amount.amount());
    entry.setCurrency(amount.currency());
    entry.setReferenceCode("LE-" + UUID.randomUUID());
    entry.setDescription(description);
    return entry;
  }
}
