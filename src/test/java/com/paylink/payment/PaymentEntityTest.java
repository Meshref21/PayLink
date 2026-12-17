package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.account.Customer;
import com.paylink.account.CustomerRepository;
import com.paylink.catalog.BillerService;
import com.paylink.catalog.BillerServiceRepository;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletRepository;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
@TestPropertySource(properties = "spring.flyway.locations=classpath:db/migration")
class PaymentEntityTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    CustomerRepository customers;
    @Autowired
    WalletRepository wallets;
    @Autowired
    BillerServiceRepository services;
    @Autowired
    PaymentRepository payments;
    @Autowired
    PaymentStatusTransitionRepository transitions;
    @Autowired
    PaymentOutboxRepository outbox;
    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void savesLoadsAndPreservesStatusAndMoneyValues() {
        Customer customer = new Customer();
        customer.setFullName("Payment Test Customer");
        customer.setPhoneNumber("01" + UUID.randomUUID().toString().replaceAll("\\D", "").substring(0, 9));
        customer.setEmail(UUID.randomUUID() + "@example.test");
        customer.setPasswordHash("test-password-hash");
        customers.saveAndFlush(customer);

        Wallet wallet = new Wallet();
        wallet.setUser(customer);
        wallet.setCurrency(Money.EGP);
        wallet.setStatus(com.paylink.wallet.WalletStatus.ACTIVE);
        wallets.saveAndFlush(wallet);

        BillerService service = services.findAll().stream().findFirst().orElseThrow();

        Payment payment = new Payment(PaymentStatus.SENT_TO_BILLER);
        payment.setReferenceCode("REF-" + UUID.randomUUID());
        payment.setCustomer(customer);
        payment.setWallet(wallet);
        payment.setService(service);
        payment.setAmount(new BigDecimal("250.50"));
        payment.setFeeAmount(new BigDecimal("2.50"));
        payment.setTotalAmount(new BigDecimal("253.00"));
        payment.setIdempotencyKey("idem-" + UUID.randomUUID());
        payment.setInputValues("{\"meterNumber\":\"EL-1001\"}");

        Payment saved = payments.saveAndFlush(payment);
        UUID id = saved.getId();
        payments.flush();

        Payment loaded = payments.findById(id).orElseThrow();

        assertThat(loaded.getStatus()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
        assertThat(loaded.getAmount()).isEqualByComparingTo("250.50");
        assertThat(loaded.getFeeAmount()).isEqualByComparingTo("2.50");
        assertThat(loaded.getTotalAmount()).isEqualByComparingTo("253.00");
        assertThat(loaded.getAmountMoney()).isEqualTo(Money.egp("250.50"));
        assertThat(loaded.getFeeAmountMoney()).isEqualTo(Money.egp("2.50"));
        assertThat(loaded.getTotalAmountMoney()).isEqualTo(Money.egp("253.00"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void paymentStatusAndOutboxEventRollBackTogether() {
        Customer customer = new Customer();
        customer.setFullName("Outbox Rollback Customer");
        customer.setPhoneNumber(
                "01" + UUID.randomUUID().toString().replaceAll("\\D", "").substring(0, 9));
        customer.setEmail(UUID.randomUUID() + "@example.test");
        customer.setPasswordHash("test-password-hash");
        customers.saveAndFlush(customer);

        Wallet wallet = new Wallet();
        wallet.setUser(customer);
        wallet.setCurrency(Money.EGP);
        wallet.setStatus(com.paylink.wallet.WalletStatus.ACTIVE);
        wallets.saveAndFlush(wallet);

        BillerService service = services.findAll().stream().findFirst().orElseThrow();
        Payment payment = new Payment(PaymentStatus.SENT_TO_BILLER);
        payment.setReferenceCode("REF-" + UUID.randomUUID());
        payment.setCustomer(customer);
        payment.setWallet(wallet);
        payment.setService(service);
        payment.setAmount(new BigDecimal("10.00"));
        payment.setFeeAmount(new BigDecimal("1.00"));
        payment.setTotalAmount(new BigDecimal("11.00"));
        payment.setIdempotencyKey("idem-" + UUID.randomUUID());
        Payment saved = payments.saveAndFlush(payment);
        long outboxCount = outbox.count();
        PaymentStatusChangeRecorder recorder =
                new PaymentStatusChangeRecorder(transitions, outbox, new ObjectMapper());
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(
                        () ->
                                transaction.executeWithoutResult(
                                        status -> {
                                            Payment managed =
                                                    payments.findByIdForUpdate(saved.getId())
                                                            .orElseThrow();
                                            managed.markUnknown();
                                            payments.saveAndFlush(managed);
                                            recorder.record(
                                                    managed,
                                                    PaymentStatus.SENT_TO_BILLER,
                                                    PaymentStatus.UNKNOWN,
                                                    "rollback test");
                                            throw new IllegalStateException("force rollback");
                                        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("force rollback");

        assertThat(payments.findById(saved.getId()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.SENT_TO_BILLER);
        assertThat(outbox.count()).isEqualTo(outboxCount);
    }
}
