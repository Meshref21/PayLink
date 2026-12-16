package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.ConfigService;
import com.paylink.account.AccountStatus;
import com.paylink.account.Agent;
import com.paylink.account.Customer;
import com.paylink.account.UserRepository;
import com.paylink.account.VerificationLevel;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerService;
import com.paylink.catalog.InputField;
import com.paylink.exceptions.IdempotencyConflictException;
import com.paylink.fees.FeeService;
import com.paylink.fraud.FraudResult;
import com.paylink.fraud.FraudRuleChain;
import com.paylink.payment.dto.BillInquiryRequest;
import com.paylink.payment.dto.BillInquiryResponse;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Hold;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.WalletStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class PaymentOrchestratorHappyPathTest {

    private final BillerCatalogService catalog = mock(BillerCatalogService.class);
    private final BillerAdapterFactory factory = mock(BillerAdapterFactory.class);
    private final UserRepository users = mock(UserRepository.class);
    private final WalletService walletService = mock(WalletService.class);
    private final FeeService feeService = mock(FeeService.class);
    private final ConfigService configService = mock(ConfigService.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentStatusTransitionRepository transitions =
            mock(PaymentStatusTransitionRepository.class);
    private final BillInquiryRepository inquiries = mock(BillInquiryRepository.class);
    private final IdempotencyRecordRepository idempotencyRecords =
            mock(IdempotencyRecordRepository.class);
    private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
    private final FraudRuleChain fraudChain = mock(FraudRuleChain.class);
    private final BillerAdapter adapter = mock(BillerAdapter.class);
    private final Clock clock = Clock.fixed(
            Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);

    private PaymentOrchestrator orchestrator;
    private UUID userId;
    private UUID serviceId;
    private Customer customer;
    private Wallet wallet;
    private Biller biller;
    private BillerService service;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager noopTxManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
        TransactionTemplate txTemplate = new TransactionTemplate(noopTxManager);
        orchestrator = new PaymentOrchestrator(
                catalog, factory, users, walletService, feeService, configService,
                payments, transitions, inquiries, idempotencyRecords, auditRecorder,
                fraudChain, txTemplate, new ObjectMapper(), clock,
                mock(ApplicationEventPublisher.class));

        userId = UUID.randomUUID();
        customer = new Customer();
        customer.setId(userId);
        customer.setVerificationLevel(VerificationLevel.BASIC);
        customer.setStatus(AccountStatus.ACTIVE);

        wallet = new Wallet();
        wallet.setId(UUID.randomUUID());
        wallet.setUser(customer);
        wallet.setCurrency(Money.EGP);
        wallet.setStatus(WalletStatus.ACTIVE);

        biller = new Biller("ElectroCo", "ELECTROCO");
        service = new BillerService(biller, "ELECTRICITY",
                new BigDecimal("5.00"), new BigDecimal("10000.00"));
        serviceId = service.getId();

        when(users.findById(userId)).thenReturn(Optional.of(customer));
        when(walletService.walletOfUser(userId)).thenReturn(wallet);
        when(catalog.requireActiveService(serviceId)).thenReturn(service);
        when(catalog.requiredFieldsOf(serviceId)).thenReturn(List.of(
                new InputField(service, "meterNumber", "TEXT", true,
                        "^(EL-[0-9]{4}|[0-9]{8,12})$")));
        when(factory.getAdapter(biller)).thenReturn(adapter);
        // Limits, daily total and velocity now live in the fraud chain: PASS by default.
        when(fraudChain.check(any(Payment.class))).thenReturn(FraudResult.pass());
    }

    @Test
    void inquireBillReturnsAmountDueFeeAndTotal() {
        when(adapter.inquire(any(BillerRequest.class))).thenReturn(
                new BillerResponse("INQ-1", null, "UNPAID", "Due 250.50 EGP", false,
                        Money.egp("250.50")));
        when(feeService.feeFor(serviceId, Money.egp("250.50"))).thenReturn(Money.egp("2.50"));
        when(inquiries.save(any(BillInquiry.class))).thenAnswer(inv -> {
            BillInquiry bi = inv.getArgument(0);
            bi.setId(UUID.randomUUID());
            return bi;
        });

        BillInquiryResponse response = orchestrator.inquireBill(
                userId, new BillInquiryRequest(serviceId, null, Map.of("meterNumber", "EL-1001")));

        assertThat(response.billerCode()).isEqualTo("ELECTROCO");
        assertThat(response.amount()).isEqualByComparingTo("250.50");
        assertThat(response.fee()).isEqualByComparingTo("2.50");
        assertThat(response.total()).isEqualByComparingTo("253.00");
        assertThat(response.billerStatus()).isEqualTo("UNPAID");
    }

    @Test
    void payBillExecutesHappyPathInStrictOrder() {
        UUID paymentId = UUID.randomUUID();
        UUID holdId = UUID.randomUUID();
        Hold hold = new Hold();
        hold.setId(holdId);
        hold.setWallet(wallet);
        hold.setPaymentId(paymentId);

        when(adapter.inquire(any(BillerRequest.class))).thenReturn(
                new BillerResponse("INQ-1", null, "UNPAID", "Due 250.50 EGP", false,
                        Money.egp("250.50")));
        when(feeService.feeFor(serviceId, Money.egp("250.50"))).thenReturn(Money.egp("2.50"));
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(paymentId);
            }
            return p;
        });
        when(payments.findById(paymentId)).thenAnswer(inv -> {
            Payment p = new Payment(PaymentStatus.SENT_TO_BILLER);
            p.setId(paymentId);
            p.setReferenceCode("PAY-123");
            p.setCustomer(customer);
            p.setWallet(wallet);
            p.setBiller(biller);
            p.setService(service);
            p.setAmount(new BigDecimal("250.50"));
            p.setFeeAmount(new BigDecimal("2.50"));
            p.setTotalAmount(new BigDecimal("253.00"));
            return Optional.of(p);
        });
        when(walletService.holdFunds(wallet.getId(), paymentId, Money.egp("253.00")))
                .thenReturn(hold);
        when(adapter.pay(any(BillerRequest.class))).thenReturn(
                new BillerResponse("PAY-123", "EC-999", "CONFIRMED", "Paid", false));

        PaymentResponse response = orchestrator.payBill(
                userId,
                new CreatePaymentRequest(serviceId, new BigDecimal("250.50"),
                        Map.of("meterNumber", "EL-1001")),
                "idem-1");

        assertThat(response.state()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(response.amount()).isEqualByComparingTo("250.50");
        assertThat(response.fee()).isEqualByComparingTo("2.50");
        assertThat(response.total()).isEqualByComparingTo("253.00");

        // fee -> fraud chain -> biller inquiry -> hold -> biller pay -> convert -> fee income -> audit
        InOrder order = inOrder(adapter, feeService, fraudChain, walletService, auditRecorder);
        order.verify(feeService).feeFor(serviceId, Money.egp("250.50"));
        order.verify(fraudChain).check(any(Payment.class));
        order.verify(adapter).inquire(any(BillerRequest.class));
        order.verify(walletService).holdFunds(wallet.getId(), paymentId, Money.egp("253.00"));
        order.verify(adapter).pay(any(BillerRequest.class));
        order.verify(walletService).convertHold(holdId);
        order.verify(walletService).recordFeeIncome(eq(paymentId), eq(Money.egp("2.50")), any());
        order.verify(auditRecorder).record(
                eq("user:" + userId), eq("PAYMENT_COMPLETED"), any(), eq("PAYMENT"), any());
    }

    @Test
    void fraudRejectionIsSavedAsRejectedAndNeverHoldsFundsOrCallsTheBiller() {
        String reason = "Daily limit of 5,000.00 EGP exceeded for a basic account"
                + " (already paid 4,900.00 today)";
        when(feeService.feeFor(serviceId, Money.egp("100.01"))).thenReturn(Money.egp("2.50"));
        when(fraudChain.check(any(Payment.class))).thenReturn(FraudResult.reject(reason));
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> orchestrator.payBill(
                userId,
                new CreatePaymentRequest(serviceId, new BigDecimal("100.01"),
                        Map.of("meterNumber", "EL-1001")),
                "idem-2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(reason);

        // the rejected payment is persisted: INITIATED -> REJECTED, two transition rows
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments, times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.REJECTED);
        verify(transitions, times(2)).save(any(PaymentStatusTransition.class));

        verify(walletService, never()).holdFunds(any(), any(), any());
        verify(adapter, never()).inquire(any());
        verify(adapter, never()).pay(any());
        verify(idempotencyRecords, never()).saveAndFlush(any());
    }

    @Test
    void blockedAccountReachesTheFraudChainAndIsRejectedWithItsReason() {
        customer.setStatus(AccountStatus.BLOCKED);
        String reason = "Account is blocked. Please contact support";
        when(feeService.feeFor(serviceId, Money.egp("50.00"))).thenReturn(Money.egp("2.50"));
        when(fraudChain.check(any(Payment.class))).thenReturn(FraudResult.reject(reason));
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> orchestrator.payBill(
                userId,
                new CreatePaymentRequest(serviceId, new BigDecimal("50.00"),
                        Map.of("meterNumber", "EL-1001")),
                "idem-blocked"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(reason);

        verify(fraudChain).check(any(Payment.class));
        verify(walletService, never()).holdFunds(any(), any(), any());
        verify(adapter, never()).pay(any());
    }

    @Test
    void rejectsInvalidInputFormatBeforeCallingBiller() {
        assertThatThrownBy(() -> orchestrator.payBill(
                userId,
                new CreatePaymentRequest(serviceId, new BigDecimal("50.00"),
                        Map.of("meterNumber", "BAD")),
                "idem-3"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("meterNumber");

        verify(fraudChain, never()).check(any());
        verify(adapter, never()).inquire(any());
        verify(walletService, never()).holdFunds(any(), any(), any());
    }

    @Test
    void duplicateIdempotencyKeyReplaysStoredResponseWithoutCallingBiller() throws Exception {
        PaymentResponse cached = new PaymentResponse(
                UUID.randomUUID(), "PAY-1", "ELECTROCO", "ELECTRICITY",
                new BigDecimal("250.50"), new BigDecimal("2.50"), new BigDecimal("253.00"),
                Money.EGP, PaymentStatus.COMPLETED, Instant.parse("2026-12-06T12:00:00Z"));
        String cachedJson = new ObjectMapper().findAndRegisterModules().writeValueAsString(cached);

        // Compute the matching hash by using a fresh orchestrator with JavaTimeModule
        TransactionTemplate noopTx = new TransactionTemplate(new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        });
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        PaymentOrchestrator javaTimeOrchestrator = new PaymentOrchestrator(
                catalog, factory, users, walletService, feeService, configService,
                payments, transitions, inquiries, idempotencyRecords, auditRecorder,
                fraudChain, noopTx, mapper, clock, mock(ApplicationEventPublisher.class));

        CreatePaymentRequest req = new CreatePaymentRequest(
                serviceId, new BigDecimal("250.50"), Map.of("meterNumber", "EL-1001"));

        // First call stores record; capture its hash, then replay with cached result
        UUID paymentId = UUID.randomUUID();
        Hold hold = new Hold();
        hold.setId(UUID.randomUUID());
        hold.setWallet(wallet);
        hold.setPaymentId(paymentId);
        when(adapter.inquire(any())).thenReturn(
                new BillerResponse("INQ-1", null, "UNPAID", "Due", false, Money.egp("250.50")));
        when(feeService.feeFor(serviceId, Money.egp("250.50"))).thenReturn(Money.egp("2.50"));
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(paymentId);
            }
            return p;
        });
        when(payments.findById(paymentId)).thenAnswer(inv -> {
            Payment p = new Payment(PaymentStatus.SENT_TO_BILLER);
            p.setId(paymentId);
            p.setReferenceCode("PAY-1");
            p.setCustomer(customer);
            p.setWallet(wallet);
            p.setBiller(biller);
            p.setService(service);
            p.setAmount(new BigDecimal("250.50"));
            p.setFeeAmount(new BigDecimal("2.50"));
            p.setTotalAmount(new BigDecimal("253.00"));
            return Optional.of(p);
        });
        when(walletService.holdFunds(any(), any(), any())).thenReturn(hold);
        when(adapter.pay(any())).thenReturn(
                new BillerResponse("PAY-1", "EC-1", "CONFIRMED", "Paid", false));

        var savedRecords = new java.util.concurrent.atomic.AtomicReference<IdempotencyRecord>();
        when(idempotencyRecords.saveAndFlush(any(IdempotencyRecord.class))).thenAnswer(inv -> {
            IdempotencyRecord rec = inv.getArgument(0);
            savedRecords.set(rec);
            return rec;
        });
        javaTimeOrchestrator.payBill(userId, req, "idem-replay");

        IdempotencyRecord stored = savedRecords.get();
        stored.setOriginalResult(cachedJson);
        when(idempotencyRecords.findById("idem-replay")).thenReturn(Optional.of(stored));

        PaymentResponse replayed = javaTimeOrchestrator.payBill(userId, req, "idem-replay");
        assertThat(replayed).isEqualTo(cached);
        verify(adapter).pay(any()); // Still only 1 call total
        verify(fraudChain, times(1)).check(any()); // the replay never reaches the chain

        // Different amount with same key -> 409 Conflict
        CreatePaymentRequest differentParams = new CreatePaymentRequest(
                serviceId, new BigDecimal("120.00"), Map.of("meterNumber", "EL-1001"));
        assertThatThrownBy(() -> javaTimeOrchestrator.payBill(userId, differentParams, "idem-replay"))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    void inFlightIdempotencyKeyThrowsConflict() {
        IdempotencyRecord inFlight = new IdempotencyRecord(
                "idem-inflight", userId, "some-other-hash", UUID.randomUUID(), null);
        when(idempotencyRecords.findById("idem-inflight")).thenReturn(Optional.of(inFlight));

        assertThatThrownBy(() -> orchestrator.payBill(
                userId,
                new CreatePaymentRequest(serviceId, new BigDecimal("50.00"),
                        Map.of("meterNumber", "EL-1001")),
                "idem-inflight"))
                .isInstanceOf(IdempotencyConflictException.class);

        verify(fraudChain, never()).check(any());
        verify(walletService, never()).holdFunds(any(), any(), any());
        verify(adapter, never()).pay(any());
    }

    @Test
    void fraudRejectedAgentPaymentCreditsNoCommission() {
        UUID agentId = UUID.randomUUID();
        Agent agent = new Agent();
        agent.setId(agentId);
        agent.setVerificationLevel(VerificationLevel.BASIC);
        agent.setStatus(AccountStatus.ACTIVE);
        Wallet agentWallet = new Wallet();
        agentWallet.setId(UUID.randomUUID());
        agentWallet.setUser(agent);
        agentWallet.setCurrency(Money.EGP);
        agentWallet.setStatus(WalletStatus.ACTIVE);
        when(users.findById(agentId)).thenReturn(Optional.of(agent));
        when(walletService.walletOfUser(agentId)).thenReturn(agentWallet);
        when(feeService.feeFor(serviceId, Money.egp("100.01"))).thenReturn(Money.egp("2.50"));
        when(fraudChain.check(any(Payment.class))).thenReturn(FraudResult.reject("limit"));
        when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> orchestrator.payBill(
                agentId,
                new CreatePaymentRequest(serviceId, new BigDecimal("100.01"),
                        Map.of("meterNumber", "EL-1001")),
                "idem-agent-reject"))
                .isInstanceOf(IllegalArgumentException.class);

        verify(walletService, never()).creditCommission(any(), any(), any(), any());
        verify(walletService, never()).holdFunds(any(), any(), any());
        verify(auditRecorder, never()).record(
                any(), org.mockito.ArgumentMatchers.eq("COMMISSION_CREDITED"),
                any(), any(), any());
    }
}