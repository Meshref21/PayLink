package com.paylink.wallet;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.Customer;
import com.paylink.account.UserRepository;
import com.paylink.catalog.BillerService;
import com.paylink.catalog.BillerServiceRepository;
import com.paylink.exceptions.InsufficientFundsException;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=100")
@Testcontainers
class WalletConcurrencyIT {

  private static final int REQUEST_COUNT = 100;
  private static final BigDecimal HOLD_AMOUNT = new BigDecimal("50.00");

  @Container
  @ServiceConnection
  static final PostgreSQLContainer<?> postgres =
      new PostgreSQLContainer<>("postgres:16-alpine")
          .withCommand("postgres", "-c", "max_connections=150");

  @Autowired private WalletService walletService;
  @Autowired private UserRepository users;
  @Autowired private BillerServiceRepository services;
  @Autowired private PaymentRepository payments;
  @Autowired private LedgerEntryRepository ledger;

  @Test
  void concurrentHoldsNeverOverdrawWallet() throws Exception {
    Customer customer = new Customer();
    String uniqueId = UUID.randomUUID().toString();
    customer.setFullName("Wallet Concurrency Test");
    customer.setPhoneNumber("wallet-" + uniqueId);
    customer.setEmail(uniqueId + "@example.test");
    customer.setPasswordHash("test-password-hash");
    users.saveAndFlush(customer);

    UUID walletId = walletService.createForUser(customer.getId()).getId();
    walletService.topUp(walletId, Money.egp("1000.00"), "concurrency integration test");
    Wallet wallet = walletService.walletOfUser(customer.getId());
    BillerService service = services.findAll().stream().findFirst().orElseThrow();
    List<Payment> newPayments = new ArrayList<>(REQUEST_COUNT);
    for (int i = 0; i < REQUEST_COUNT; i++) {
      newPayments.add(createPayment(customer, wallet, service));
    }
    List<UUID> paymentIds =
        payments.saveAllAndFlush(newPayments).stream().map(Payment::getId).toList();

    ExecutorService executor = Executors.newFixedThreadPool(REQUEST_COUNT);
    CountDownLatch ready = new CountDownLatch(REQUEST_COUNT);
    CountDownLatch start = new CountDownLatch(1);
    List<String> unexpectedErrors = new CopyOnWriteArrayList<>();
    List<Future<HoldResult>> results = new ArrayList<>(REQUEST_COUNT);
    try {
      for (int i = 0; i < REQUEST_COUNT; i++) {
        int requestIndex = i;
        results.add(
            executor.submit(
                () -> {
                  ready.countDown();
                  try {
                    if (!start.await(30, TimeUnit.SECONDS)) {
                      throw new IllegalStateException("Timed out waiting for concurrent start");
                    }
                    walletService.holdFunds(
                        walletId, paymentIds.get(requestIndex), Money.egp("50.00"));
                    return HoldResult.SUCCESS;
                  } catch (InsufficientFundsException expected) {
                    return HoldResult.REJECTED;
                  } catch (Exception error) {
                    unexpectedErrors.add(
                        error.getClass().getName() + ": " + error.getMessage());
                    return HoldResult.ERROR;
                  }
                }));
      }

      assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
      start.countDown();

      int successfulRequests = 0;
      int rejectedRequests = 0;
      for (Future<HoldResult> result : results) {
        switch (result.get(120, TimeUnit.SECONDS)) {
          case SUCCESS -> successfulRequests++;
          case REJECTED -> rejectedRequests++;
          case ERROR -> {
            // Reported via unexpectedErrors below.
          }
        }
      }

      BigDecimal successfulAmount =
          HOLD_AMOUNT.multiply(BigDecimal.valueOf(successfulRequests));
      BigDecimal totalDebited =
          ledger.sumAmount(walletId, BalanceBucket.AVAILABLE, EntryDirection.DEBIT);
      Money finalAvailableBalance = walletService.getAvailableBalance(walletId);
      Money finalHeldBalance = walletService.getHeldBalance(walletId);

      assertThat(unexpectedErrors)
          .as("Unexpected hold errors: %s", unexpectedErrors)
          .isEmpty();
      assertThat(successfulRequests).isEqualTo(20);
      assertThat(rejectedRequests).isEqualTo(80);
      assertThat(finalAvailableBalance.isZero()).isTrue();
      assertThat(finalAvailableBalance.isNegative()).isFalse();
      assertThat(finalHeldBalance.amount()).isEqualByComparingTo("1000.00");
      assertThat(totalDebited).isEqualByComparingTo(successfulAmount);
      assertThat(totalDebited).isEqualByComparingTo("1000.00");
    } finally {
      start.countDown();
      executor.shutdownNow();
      executor.awaitTermination(30, TimeUnit.SECONDS);
    }
  }

  private Payment createPayment(Customer customer, Wallet wallet, BillerService service) {
    UUID uniqueId = UUID.randomUUID();
    Payment payment = new Payment(PaymentStatus.INITIATED);
    payment.setReferenceCode("PAY-" + uniqueId);
    payment.setCustomer(customer);
    payment.setWallet(wallet);
    payment.setService(service);
    payment.setAmount(HOLD_AMOUNT);
    payment.setFeeAmount(BigDecimal.ZERO);
    payment.setTotalAmount(HOLD_AMOUNT);
    payment.setIdempotencyKey("wallet-concurrency-" + uniqueId);
    return payment;
  }

  private enum HoldResult {
    SUCCESS,
    REJECTED,
    ERROR
  }
}
