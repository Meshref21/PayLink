package com.paylink.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.account.Admin;
import com.paylink.account.Customer;
import com.paylink.account.Role;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests of the ledger-based wallet rules (FR-3, FR-4, FR-5, FR-12). */
@ExtendWith(MockitoExtension.class)
class WalletServiceTest {

  @Mock
  private WalletRepository wallets;

  @Mock
  private LedgerEntryRepository ledger;

  @Mock
  private HoldRepository holds;

  @Mock
  private UserRepository users;

  private WalletServiceImpl service;

  private UUID walletId;
  private Wallet wallet;
  private User user;

  @BeforeEach
  void setUp() {
    service = new WalletServiceImpl(wallets, ledger, holds, users);
    walletId = UUID.randomUUID();
    user = new Customer();
    user.setId(UUID.randomUUID());
    wallet = new Wallet();
    wallet.setId(walletId);
    wallet.setUser(user);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
  }

  @Test
  void holdFundsSetsExpiryOnTheHold() {
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("500.00"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(BigDecimal.ZERO);
    when(holds.save(any(Hold.class))).thenAnswer(inv -> inv.getArgument(0));
    when(ledger.save(any(LedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

    Hold hold = service.holdFunds(walletId, UUID.randomUUID(), new BigDecimal("50.00"));

    assertThat(hold.getExpiresAt()).isAfter(Instant.now());
  }

  @Test
  void createForUserCreatesActiveEgpWallet() {
    when(users.getReferenceById(user.getId())).thenReturn(user);
    when(wallets.save(any(Wallet.class))).thenAnswer(inv -> inv.getArgument(0));

    Wallet created = service.createForUser(user.getId());

    assertThat(created.getUserId()).isEqualTo(user.getId());
    assertThat(created.getStatus()).isEqualTo(WalletStatus.ACTIVE);
    assertThat(created.getCurrency()).isEqualTo("EGP");
  }

  @Test
  void topUpWritesCreditEntryIntoAvailableBucket() {
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.save(any(LedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

    service.topUp(walletId, new BigDecimal("100.00"), "simulated card");

    ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger).save(captor.capture());
    LedgerEntry saved = captor.getValue();
    assertThat(saved.getEntryType()).isEqualTo(LedgerEntryType.TOP_UP);
    assertThat(saved.getBalanceBucket()).isEqualTo(BalanceBucket.AVAILABLE);
    assertThat(saved.getDirection()).isEqualTo(EntryDirection.CREDIT);
    assertThat(saved.getAmount()).isEqualByComparingTo("100.00");
    assertThat(saved.getReferenceCode()).isNotBlank();
  }

  @Test
  void topUpRejectsZeroOrNegativeAmount() {
    assertThatThrownBy(() -> service.topUp(walletId, BigDecimal.ZERO, "card"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.topUp(walletId, new BigDecimal("-5.00"), "card"))
        .isInstanceOf(IllegalArgumentException.class);
    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void availableBalanceIsCreditsMinusDebits() {
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("150.00"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(new BigDecimal("50.00"));

    assertThat(service.getAvailableBalance(walletId)).isEqualByComparingTo("100.00");
  }

  @Test
  void heldBalanceIsHeldCreditsMinusHeldDebits() {
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.sumAmount(walletId, BalanceBucket.HELD, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("352.50"));
    when(ledger.sumAmount(walletId, BalanceBucket.HELD, EntryDirection.DEBIT))
        .thenReturn(BigDecimal.ZERO);

    assertThat(service.getHeldBalance(walletId)).isEqualByComparingTo("352.50");
  }

  @Test
  void holdFundsDebitsAvailableAndCreditsHeld() {
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("500.00"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(BigDecimal.ZERO);
    when(holds.save(any(Hold.class))).thenAnswer(inv -> inv.getArgument(0));
    when(ledger.save(any(LedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

    UUID paymentId = UUID.randomUUID();
    Hold hold = service.holdFunds(walletId, paymentId, new BigDecimal("352.50"));

    assertThat(hold.getStatus()).isEqualTo(HoldStatus.ACTIVE);
    assertThat(hold.getPaymentId()).isEqualTo(paymentId);
    ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger, org.mockito.Mockito.times(2)).save(captor.capture());
    assertThat(captor.getAllValues())
        .anySatisfy(
            e -> {
              assertThat(e.getBalanceBucket()).isEqualTo(BalanceBucket.AVAILABLE);
              assertThat(e.getDirection()).isEqualTo(EntryDirection.DEBIT);
            })
        .anySatisfy(
            e -> {
              assertThat(e.getBalanceBucket()).isEqualTo(BalanceBucket.HELD);
              assertThat(e.getDirection()).isEqualTo(EntryDirection.CREDIT);
            });
  }

  @Test
  void holdFundsRejectsWhenBalanceIsTooLow() {
    when(wallets.findById(walletId)).thenReturn(Optional.of(wallet));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.CREDIT))
        .thenReturn(new BigDecimal("100.00"));
    when(ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT))
        .thenReturn(new BigDecimal("90.00"));

    assertThatThrownBy(() -> service.holdFunds(walletId, UUID.randomUUID(), new BigDecimal("50.00")))
        .isInstanceOf(InsufficientFundsException.class);
    verify(holds, never()).save(any(Hold.class));
    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void releaseHoldReturnsMoneyToAvailable() {
    Hold hold = new Hold();
    hold.setWallet(wallet);
    hold.setPaymentId(UUID.randomUUID());
    hold.setAmount(new BigDecimal("352.50"));
    hold.setCurrency("EGP");
    hold.setStatus(HoldStatus.ACTIVE);
    when(holds.findById(hold.getId())).thenReturn(Optional.of(hold));
    when(holds.save(any(Hold.class))).thenAnswer(inv -> inv.getArgument(0));
    when(ledger.save(any(LedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

    service.releaseHold(hold.getId());

    ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger, org.mockito.Mockito.times(2)).save(captor.capture());
    assertThat(captor.getAllValues())
        .anySatisfy(
            e -> {
              assertThat(e.getEntryType()).isEqualTo(LedgerEntryType.HOLD_RELEASED);
              assertThat(e.getBalanceBucket()).isEqualTo(BalanceBucket.HELD);
              assertThat(e.getDirection()).isEqualTo(EntryDirection.DEBIT);
            })
        .anySatisfy(
            e -> {
              assertThat(e.getEntryType()).isEqualTo(LedgerEntryType.HOLD_RELEASED);
              assertThat(e.getBalanceBucket()).isEqualTo(BalanceBucket.AVAILABLE);
              assertThat(e.getDirection()).isEqualTo(EntryDirection.CREDIT);
            });
    assertThat(hold.getStatus()).isEqualTo(HoldStatus.RELEASED);
    assertThat(hold.getResolvedAt()).isNotNull();
  }

  @Test
  void releaseHoldRefusesAlreadyResolvedHold() {
    Hold hold = new Hold();
    hold.setWallet(wallet);
    hold.setPaymentId(UUID.randomUUID());
    hold.setAmount(new BigDecimal("10.00"));
    hold.setCurrency("EGP");
    hold.setStatus(HoldStatus.CONVERTED);
    when(holds.findById(hold.getId())).thenReturn(Optional.of(hold));

    assertThatThrownBy(() -> service.releaseHold(hold.getId()))
        .isInstanceOf(IllegalStateException.class);
    verify(ledger, never()).save(any(LedgerEntry.class));
  }

  @Test
  void convertHoldDrainsHeldBucketOnly() {
    Hold hold = new Hold();
    hold.setWallet(wallet);
    hold.setPaymentId(UUID.randomUUID());
    hold.setAmount(new BigDecimal("352.50"));
    hold.setCurrency("EGP");
    hold.setStatus(HoldStatus.ACTIVE);
    when(holds.findById(hold.getId())).thenReturn(Optional.of(hold));
    when(holds.save(any(Hold.class))).thenAnswer(inv -> inv.getArgument(0));
    when(ledger.save(any(LedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

    service.convertHold(hold.getId());

    ArgumentCaptor<LedgerEntry> captor = ArgumentCaptor.forClass(LedgerEntry.class);
    verify(ledger).save(captor.capture());
    assertThat(captor.getValue().getBalanceBucket()).isEqualTo(BalanceBucket.HELD);
    assertThat(captor.getValue().getDirection()).isEqualTo(EntryDirection.DEBIT);
    assertThat(captor.getValue().getEntryType()).isEqualTo(LedgerEntryType.HOLD_CONVERTED);
    assertThat(hold.getStatus()).isEqualTo(HoldStatus.CONVERTED);
  }

  @Test
  void balanceRequestForUnknownWalletFails() {
    when(wallets.findById(walletId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getAvailableBalance(walletId))
        .isInstanceOf(WalletNotFoundException.class);
  }

  @Test
  void requireWalletOwnerRejectsStaffRoles() {
    Admin admin = new Admin();
    admin.setId(UUID.randomUUID());
    admin.setRole(Role.ADMIN);

    assertThatThrownBy(() -> service.requireWalletOwner(admin))
        .isInstanceOf(com.paylink.wallet.WalletNotPermittedException.class);
  }
}
