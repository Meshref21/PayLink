package com.paylink.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.account.Admin;
import com.paylink.account.Customer;
import com.paylink.account.UserRepository;
import com.paylink.exceptions.InsufficientFundsException;
import com.paylink.exceptions.WalletNotFoundException;
import com.paylink.exceptions.WalletNotPermittedException;
import com.paylink.shared.money.Money;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WalletServiceImplTest {

  @Mock private WalletRepository wallets;
  @Mock private LedgerEntryRepository ledger;
  @Mock private HoldRepository holds;
  @Mock private UserRepository users;
  @Mock private EntityManager entityManager;

  private WalletServiceImpl walletService;

  @BeforeEach
  void setUp() {
    walletService = new WalletServiceImpl(wallets, ledger, holds, users, entityManager);
  }

  @Test
  void availableBalanceIsCreditsMinusDebits() {
    UUID walletId = UUID.randomUUID();
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet(walletId)));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("125.50"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(new BigDecimal("25.25"));

    assertThat(walletService.getAvailableBalance(walletId))
        .isEqualTo(Money.egp("100.25"));
  }

  @Test
  void topUpWritesAnAvailableCreditLedgerEntry() {
    UUID walletId = UUID.randomUUID();
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet(walletId)));
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    LedgerEntry saved =
        walletService.topUp(walletId, Money.egp("50.00"), "cash");

    assertThat(saved.getWallet().getId()).isEqualTo(walletId);
    assertThat(saved.getEntryType()).isEqualTo(LedgerEntryType.TOP_UP);
    assertThat(saved.getBalanceBucket()).isEqualTo(BalanceBucket.AVAILABLE);
    assertThat(saved.getDirection()).isEqualTo(EntryDirection.CREDIT);
    assertThat(saved.getAmount()).isEqualByComparingTo("50.00");
    assertThat(saved.getCurrency()).isEqualTo("EGP");
    assertThat(saved.getReferenceCode()).startsWith("LE-");
  }

  @Test
  void topUpRejectsZeroOrNegativeAmount() {
    assertThatThrownBy(() -> walletService.topUp(UUID.randomUUID(), Money.zeroEgp(), "cash"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> walletService.topUp(UUID.randomUUID(), Money.egp("-1.00"), "cash"))
        .isInstanceOf(IllegalArgumentException.class);

    verify(wallets, never()).findById(any());
  }

  @Test
  void holdFundsMovesValueFromAvailableToHeldInLedger() {
    UUID walletId = UUID.randomUUID();
    UUID paymentId = UUID.randomUUID();
    Wallet wallet = wallet(walletId);
    when(wallets.findByIdForUpdate(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("100.00"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(new BigDecimal("10.00"));
    when(holds.save(any(Hold.class))).thenAnswer(invocation -> invocation.getArgument(0));
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Hold hold = walletService.holdFunds(walletId, paymentId, Money.egp("30.00"));

    assertThat(hold.getWallet()).isSameAs(wallet);
    assertThat(hold.getPaymentId()).isEqualTo(paymentId);
    assertThat(hold.getAmount()).isEqualByComparingTo("30.00");
    assertThat(hold.getStatus()).isEqualTo(HoldStatus.ACTIVE);

    ArgumentCaptor<LedgerEntry> entries = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger, times(2)).save(entries.capture());
    List<LedgerEntry> savedEntries = entries.getAllValues();
    assertThat(savedEntries)
        .extracting(LedgerEntry::getBalanceBucket)
        .containsExactly(BalanceBucket.AVAILABLE, BalanceBucket.HELD);
    assertThat(savedEntries)
        .extracting(LedgerEntry::getDirection)
        .containsExactly(EntryDirection.DEBIT, EntryDirection.CREDIT);
    assertThat(savedEntries)
        .allSatisfy(entry -> assertThat(entry.getAmount()).isEqualByComparingTo("30.00"));
  }

  @Test
  void holdFundsRejectsInsufficientBalanceWithoutSavingAnything() {
    UUID walletId = UUID.randomUUID();
    when(wallets.findByIdForUpdate(walletId)).thenReturn(Optional.of(wallet(walletId)));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("20.00"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(BigDecimal.ZERO);

    assertThatThrownBy(
            () ->
                walletService.holdFunds(
                    walletId, UUID.randomUUID(), Money.egp("20.01")))
        .isInstanceOf(InsufficientFundsException.class);

    verify(holds, never()).save(any(Hold.class));
    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void rejectsAmountWithDifferentWalletCurrency() {
    UUID walletId = UUID.randomUUID();
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet(walletId)));

    assertThatThrownBy(
            () -> walletService.topUp(walletId, Money.of("10.00", "USD"), "cash"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("does not match amount currency");

    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void releaseHoldReturnsHeldValueToAvailableAndResolvesHold() {
    UUID holdId = UUID.randomUUID();
    Hold hold = activeHold(holdId);
    when(holds.findWalletIdById(holdId)).thenReturn(Optional.of(hold.getWallet().getId()));
    when(wallets.findByIdForUpdate(hold.getWallet().getId()))
        .thenReturn(Optional.of(hold.getWallet()));
    when(holds.findById(holdId)).thenReturn(Optional.of(hold));
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    walletService.releaseHold(holdId);
    walletService.releaseHold(holdId);

    assertThat(hold.getStatus()).isEqualTo(HoldStatus.RELEASED);
    assertThat(hold.getResolvedAt()).isNotNull();
    ArgumentCaptor<LedgerEntry> entries = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger, times(2)).save(entries.capture());
    assertThat(entries.getAllValues())
        .extracting(LedgerEntry::getBalanceBucket)
        .containsExactly(BalanceBucket.HELD, BalanceBucket.AVAILABLE);
    assertThat(entries.getAllValues())
        .extracting(LedgerEntry::getDirection)
        .containsExactly(EntryDirection.DEBIT, EntryDirection.CREDIT);
  }

  @Test
  void convertHoldDebitsHeldValueAndResolvesHold() {
    UUID holdId = UUID.randomUUID();
    Hold hold = activeHold(holdId);
    when(holds.findWalletIdById(holdId)).thenReturn(Optional.of(hold.getWallet().getId()));
    when(wallets.findByIdForUpdate(hold.getWallet().getId()))
        .thenReturn(Optional.of(hold.getWallet()));
    when(holds.findById(holdId)).thenReturn(Optional.of(hold));
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    walletService.convertHold(holdId);
    walletService.convertHold(holdId);

    assertThat(hold.getStatus()).isEqualTo(HoldStatus.CONVERTED);
    assertThat(hold.getResolvedAt()).isNotNull();
    ArgumentCaptor<LedgerEntry> entry = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger).save(entry.capture());
    assertThat(entry.getValue().getBalanceBucket()).isEqualTo(BalanceBucket.HELD);
    assertThat(entry.getValue().getDirection()).isEqualTo(EntryDirection.DEBIT);
    assertThat(entry.getValue().getEntryType()).isEqualTo(LedgerEntryType.HOLD_CONVERTED);
  }

  @Test
  void convertingAnAlreadyResolvedHoldDoesNotWriteAnotherLedgerEntry() {
    UUID holdId = UUID.randomUUID();
    Hold hold = activeHold(holdId);
    hold.setStatus(HoldStatus.RELEASED);
    when(holds.findWalletIdById(holdId)).thenReturn(Optional.of(hold.getWallet().getId()));
    when(wallets.findByIdForUpdate(hold.getWallet().getId()))
        .thenReturn(Optional.of(hold.getWallet()));
    when(holds.findById(holdId)).thenReturn(Optional.of(hold));

    walletService.convertHold(holdId);

    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void releasingAnAlreadyResolvedHoldDoesNotWriteAnotherLedgerEntry() {
    UUID holdId = UUID.randomUUID();
    Hold hold = activeHold(holdId);
    hold.setStatus(HoldStatus.CONVERTED);
    when(holds.findWalletIdById(holdId)).thenReturn(Optional.of(hold.getWallet().getId()));
    when(wallets.findByIdForUpdate(hold.getWallet().getId()))
        .thenReturn(Optional.of(hold.getWallet()));
    when(holds.findById(holdId)).thenReturn(Optional.of(hold));

    walletService.releaseHold(holdId);

    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void holdResolutionLocksWalletBeforeLoadingHold() {
    UUID holdId = UUID.randomUUID();
    Hold hold = activeHold(holdId);
    when(holds.findWalletIdById(holdId)).thenReturn(Optional.of(hold.getWallet().getId()));
    when(wallets.findByIdForUpdate(hold.getWallet().getId()))
        .thenReturn(Optional.of(hold.getWallet()));
    when(holds.findById(holdId)).thenReturn(Optional.of(hold));
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    walletService.convertHold(holdId);

    InOrder lockOrder = inOrder(holds, wallets, entityManager);
    lockOrder.verify(holds).findWalletIdById(holdId);
    lockOrder.verify(wallets).findByIdForUpdate(hold.getWallet().getId());
    lockOrder.verify(holds).findById(holdId);
    lockOrder.verify(entityManager).refresh(hold);
  }

  @Test
  void missingWalletThrowsWalletNotFound() {
    UUID walletId = UUID.randomUUID();
    when(wallets.findById(walletId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> walletService.getAvailableBalance(walletId))
        .isInstanceOf(WalletNotFoundException.class);
  }

  @Test
  void staffCannotOwnWallet() {
    assertThatThrownBy(() -> walletService.requireWalletOwner(new Admin()))
        .isInstanceOf(WalletNotPermittedException.class);

    walletService.requireWalletOwner(new Customer());
  }

  @Test
  void recordFeeIncomeSavesPlatformCreditEntryWithNullWallet() {
    UUID paymentId = UUID.randomUUID();
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    LedgerEntry saved =
        walletService.recordFeeIncome(paymentId, Money.egp("2.50"), "Service fee");

    assertThat(saved.getWallet()).isNull();
    assertThat(saved.getPaymentId()).isEqualTo(paymentId);
    assertThat(saved.getEntryType()).isEqualTo(LedgerEntryType.FEE_INCOME);
    assertThat(saved.getBalanceBucket()).isEqualTo(BalanceBucket.AVAILABLE);
    assertThat(saved.getDirection()).isEqualTo(EntryDirection.CREDIT);
    assertThat(saved.getAmount()).isEqualByComparingTo("2.50");
  }

  @Test
  void refundPaymentCreditsAvailableBalanceWithRefundEntry() {
    UUID walletId = UUID.randomUUID();
    UUID paymentId = UUID.randomUUID();
    when(wallets.findByIdForUpdate(walletId)).thenReturn(Optional.of(wallet(walletId)));
    when(ledger.save(any(LedgerEntry.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    LedgerEntry saved =
        walletService.refundPayment(walletId, paymentId, Money.egp("253.00"), "Refund");

    assertThat(saved.getWallet().getId()).isEqualTo(walletId);
    assertThat(saved.getPaymentId()).isEqualTo(paymentId);
    assertThat(saved.getEntryType()).isEqualTo(LedgerEntryType.REFUND);
    assertThat(saved.getBalanceBucket()).isEqualTo(BalanceBucket.AVAILABLE);
    assertThat(saved.getDirection()).isEqualTo(EntryDirection.CREDIT);
    assertThat(saved.getAmount()).isEqualByComparingTo("253.00");
  }

  @Test
  void refundPaymentRejectsNonPositiveAmount() {
    assertThatThrownBy(
            () ->
                walletService.refundPayment(
                    UUID.randomUUID(), UUID.randomUUID(), Money.zeroEgp(), "Refund"))
        .isInstanceOf(IllegalArgumentException.class);
    verify(wallets, never()).findByIdForUpdate(any());
    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void recordFeeIncomeSkipsZeroPromotionFee() {
    LedgerEntry saved =
        walletService.recordFeeIncome(UUID.randomUUID(), Money.zeroEgp(), "Promo zero fee");

    assertThat(saved).isNull();
    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  private Wallet wallet(UUID id) {
    Wallet wallet = new Wallet();
    wallet.setId(id);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
    return wallet;
  }

  private Hold activeHold(UUID id) {
    Hold hold = new Hold();
    hold.setId(id);
    hold.setWallet(wallet(UUID.randomUUID()));
    hold.setPaymentId(UUID.randomUUID());
    hold.setAmount(new BigDecimal("25.00"));
    hold.setCurrency("EGP");
    hold.setStatus(HoldStatus.ACTIVE);
    return hold;
  }
}
