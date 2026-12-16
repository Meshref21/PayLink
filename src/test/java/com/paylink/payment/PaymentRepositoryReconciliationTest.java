package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.Customer;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletStatus;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs against real PostgreSQL: checks {@link PaymentRepository#findForReconciliation}
 * filtering by biller, Cairo day window, and excluded statuses.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PaymentRepositoryReconciliationTest {

  private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
  private static final UUID ELECTRO_ID =
      UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID ELECTRO_SERVICE_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID AQUA_ID =
      UUID.fromString("10000000-0000-0000-0000-000000000002");
  private static final UUID AQUA_SERVICE_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000002");

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired private PaymentRepository repository;
  @Autowired private TestEntityManager em;

  @Test
  void findsOnlyMatchingBillerWindowAndStatuses() {
    Customer customer = new Customer();
    customer.setFullName("Test Customer");
    customer.setPhoneNumber("01012345678");
    customer.setEmail("recon@example.test");
    customer.setPasswordHash("hash");
    em.persist(customer);

    Wallet wallet = new Wallet();
    wallet.setUser(customer);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
    em.persist(wallet);

    Biller electro = em.find(Biller.class, ELECTRO_ID);
    BillerService electroSvc = em.find(BillerService.class, ELECTRO_SERVICE_ID);
    Biller aqua = em.find(Biller.class, AQUA_ID);
    BillerService aquaSvc = em.find(BillerService.class, AQUA_SERVICE_ID);

    LocalDate targetDate = LocalDate.of(2026, 12, 15);
    Instant from = targetDate.atStartOfDay(CAIRO).toInstant();
    Instant to = targetDate.plusDays(1).atStartOfDay(CAIRO).toInstant();

    // 23:30 Cairo time on the day before (outside window)
    Instant dayBefore2330 = targetDate.minusDays(1).atTime(23, 30).atZone(CAIRO).toInstant();
    // 00:30 Cairo time on target date (22:30 UTC previous day, inside Cairo window)
    Instant cairoMidnightPlus30 = targetDate.atTime(0, 30).atZone(CAIRO).toInstant();
    Instant midday = targetDate.atTime(12, 0).atZone(CAIRO).toInstant();

    savePayment("REC-BEFORE", PaymentStatus.COMPLETED, electro, electroSvc, customer, wallet,
        dayBefore2330);
    savePayment("REC-AT-END", PaymentStatus.COMPLETED, electro, electroSvc, customer, wallet, to);
    savePayment("REC-OTHER-BILLER", PaymentStatus.COMPLETED, aqua, aquaSvc, customer, wallet,
        midday);
    savePayment("REC-INITIATED", PaymentStatus.INITIATED, electro, electroSvc, customer, wallet,
        midday);
    savePayment("REC-HELD", PaymentStatus.FUNDS_HELD, electro, electroSvc, customer, wallet,
        midday);
    savePayment("REC-REJECTED", PaymentStatus.REJECTED, electro, electroSvc, customer, wallet,
        midday);

    savePayment("REC-CAIRO-EARLY", PaymentStatus.COMPLETED, electro, electroSvc, customer, wallet,
        cairoMidnightPlus30);
    savePayment("REC-SENT", PaymentStatus.SENT_TO_BILLER, electro, electroSvc, customer, wallet,
        midday);
    savePayment("REC-UNKNOWN", PaymentStatus.UNKNOWN, electro, electroSvc, customer, wallet,
        midday);
    savePayment("REC-FAILED", PaymentStatus.FAILED, electro, electroSvc, customer, wallet, midday);
    savePayment("REC-REFUNDED", PaymentStatus.REFUNDED, electro, electroSvc, customer, wallet,
        midday);

    em.flush();
    em.clear();

    List<Payment> found =
        repository.findForReconciliation(
            ELECTRO_ID,
            from,
            to,
            Set.of(PaymentStatus.INITIATED, PaymentStatus.FUNDS_HELD, PaymentStatus.REJECTED));

    assertThat(found)
        .extracting(Payment::getReferenceCode)
        .containsExactlyInAnyOrder(
            "REC-CAIRO-EARLY", "REC-SENT", "REC-UNKNOWN", "REC-FAILED", "REC-REFUNDED");
  }

  private void savePayment(
      String ref,
      PaymentStatus status,
      Biller biller,
      BillerService service,
      Customer customer,
      Wallet wallet,
      Instant createdAt) {
    Payment p = new Payment(status);
    p.setReferenceCode(ref);
    p.setCustomer(customer);
    p.setWallet(wallet);
    p.setBiller(biller);
    p.setService(service);
    p.setAmount(new BigDecimal("100.00"));
    p.setFeeAmount(new BigDecimal("2.00"));
    p.setTotalAmount(new BigDecimal("102.00"));
    p.setIdempotencyKey("idem-" + ref);
    em.persist(p);
    em.flush();
    em.getEntityManager()
        .createNativeQuery("UPDATE payments SET created_at = :ts WHERE id = :id")
        .setParameter("ts", Timestamp.from(createdAt))
        .setParameter("id", p.getId())
        .executeUpdate();
  }
}
