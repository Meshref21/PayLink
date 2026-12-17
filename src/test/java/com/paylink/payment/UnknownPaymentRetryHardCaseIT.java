package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.BalanceResponse;
import com.paylink.wallet.TopUpRequest;
import com.paylink.wallet.TopUpResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration tests for hard case #2: timed-out payments remain Unknown until
 * re-query settles them.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"paylink.retry.poll-ms=200", "paylink.scheduling.enabled=true"})
@Testcontainers
class UnknownPaymentRetryHardCaseIT {

    private static final UUID ELECTRO_SERVICE = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final BigDecimal AMOUNT = new BigDecimal("250.50");
    private static final BigDecimal FEE = new BigDecimal("2.50");
    private static final BigDecimal TOTAL = new BigDecimal("253.00");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private RetryScheduler retryScheduler;
    @Autowired
    private PaymentOutboxPublisher outboxPublisher;

    /**
     * Replaces the ELECTROCO adapter in the factory, so no real biller is
     * contacted.
     */
    @MockitoBean(name = "ELECTROCO")
    private BillerAdapter billerAdapter;

    private final AtomicReference<BillerResponse> queryAnswer = new AtomicReference<>();

    @BeforeEach
    void configureStubBiller() {
        queryAnswer.set(new BillerResponse(null, null, "PENDING", "Still processing", false));
        when(billerAdapter.inquire(any(BillerRequest.class))).thenAnswer(invocation -> {
            BillerRequest request = invocation.getArgument(0);
            return new BillerResponse(
                    request.reference(), null, "UNPAID", "Bill found", false,
                    Money.of(AMOUNT, Money.EGP));
        });
        when(billerAdapter.pay(any(BillerRequest.class))).thenAnswer(invocation -> {
            BillerRequest request = invocation.getArgument(0);
            return new BillerResponse(
                    request.reference(), null, "TIMED_OUT", "Biller request timed out", true);
        });
        when(billerAdapter.queryStatus(anyString())).thenAnswer(invocation -> {
            String reference = invocation.getArgument(0);
            BillerResponse answer = queryAnswer.get();
            return new BillerResponse(
                    reference,
                    answer.billerTransactionId(),
                    answer.status(),
                    answer.message(),
                    answer.timedOut());
        });
    }

    @Test
    void paymentTimeoutKeepsHoldAndSchedulesFirstRequery() {
        PaymentFlow flow = submitTimedOutPayment();
        PaymentResponse response = flow.payment();
        outboxPublisher.publishPendingEvents();
        UUID paymentId = response.paymentId();
        UUID holdId = holdId(paymentId);
        BalanceResponse heldBalance = balance(flow.token()).getBody();

        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(flow.status()).isEqualTo(HttpStatus.CREATED);
        softly.assertThat(response.state()).isEqualTo(PaymentStatus.UNKNOWN);
        softly.assertThat(response.message())
                .containsIgnoringCase("process");
        softly.assertThat(jdbc.queryForObject(
                "SELECT state FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("UNKNOWN");
        softly.assertThat(jdbc.queryForObject(
                "SELECT status FROM holds WHERE id = ?", String.class, holdId))
                .isEqualTo("ACTIVE");
        softly.assertThat(jdbc.queryForObject(
                "SELECT amount FROM holds WHERE id = ?", BigDecimal.class, holdId))
                .isEqualByComparingTo(TOTAL);
        softly.assertThat(heldBalance.held()).isEqualByComparingTo(TOTAL);
        softly.assertThat(heldBalance.available())
                .isEqualByComparingTo("247.00");
        List<Map<String, Object>> timeoutEntries = paymentLedger(paymentId);
        softly.assertThat(timeoutEntries).hasSize(2);
        softly.assertThat(timeoutEntries)
                .extracting(row -> row.get("entry_type"))
                .containsOnly("HOLD_PLACED");
        softly.assertThat(retryScheduled(paymentId)).isTrue();
        softly.assertThat(retryAttempts(paymentId)).isZero();
        softly.assertAll();
    }

    @Test
    void confirmedRequeryCompletesPaymentConvertsHoldAndRecordsChargeAndFee() {
        PaymentFlow flow = submitTimedOutPayment();
        UUID paymentId = flow.payment().paymentId();
        queryAnswer.set(new BillerResponse(null, "EC-RETRY-1", "CONFIRMED", "Confirmed", false));

        assertThat(retryScheduler.runNow(paymentId, 1))
                .isEqualTo(RetryCommand.Outcome.CONFIRMED);

        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED");
        assertThat(holdStatus(paymentId)).isEqualTo("CONVERTED");
        List<Map<String, Object>> entries = paymentLedger(paymentId);
        assertThat(entries)
                .extracting(row -> row.get("entry_type"))
                .contains("HOLD_CONVERTED", "FEE_INCOME");
        assertThat(entries)
                .filteredOn(row -> "FEE_INCOME".equals(row.get("entry_type")))
                .singleElement()
                .satisfies(row -> assertThat(new BigDecimal(row.get("amount").toString()))
                        .isEqualByComparingTo(FEE));
        assertThat(retryScheduled(paymentId)).isFalse();
    }

    @Test
    void refusedRequeryRefundsPaymentReleasesHoldAndRestoresBalance() {
        PaymentFlow flow = submitTimedOutPayment();
        UUID paymentId = flow.payment().paymentId();
        queryAnswer.set(new BillerResponse(null, "EC-RETRY-2", "REFUSED", "Refused", false));

        assertThat(retryScheduler.runNow(paymentId, 1))
                .isEqualTo(RetryCommand.Outcome.REFUSED);

        assertThat(paymentState(paymentId)).isEqualTo("REFUNDED");
        assertThat(holdStatus(paymentId)).isEqualTo("RELEASED");
        assertThat(ledgerCount(paymentId, "HOLD_RELEASED")).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'PAYMENT_REFUNDED' "
                        + "AND entity_id = ?",
                Integer.class,
                flow.payment().referenceCode())).isEqualTo(1);
        assertThat(jdbc.queryForList(
                "SELECT to_state FROM payment_status_transitions "
                        + "WHERE payment_id = ? ORDER BY changed_at ASC",
                String.class,
                paymentId)).containsExactly(
                        "INITIATED", "FUNDS_HELD", "SENT_TO_BILLER",
                        "UNKNOWN", "FAILED", "REFUNDED");
        BalanceResponse restored = balance(flow.token()).getBody();
        assertThat(restored.available()).isEqualByComparingTo("500.00");
        assertThat(restored.held()).isEqualByComparingTo("0.00");
        assertThat(retryScheduled(paymentId)).isFalse();
    }

    @Test
    void refusedRequeryReplayOfIdempotencyKeyReturnsRefunded() {
        String key = "retry-refund-" + UUID.randomUUID();
        PaymentFlow flow = submitTimedOutPayment(key);
        UUID paymentId = flow.payment().paymentId();
        assertThat(flow.payment().state()).isEqualTo(PaymentStatus.UNKNOWN);
        queryAnswer.set(new BillerResponse(null, "EC-RETRY-3", "REFUSED", "Refused", false));

        assertThat(retryScheduler.runNow(paymentId, 1))
                .isEqualTo(RetryCommand.Outcome.REFUSED);

        ResponseEntity<PaymentResponse> replay = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE, AMOUNT, Map.of("meterNumber", "EL-1001")),
                        bearer(flow.token(), key)),
                PaymentResponse.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getBody()).isNotNull();
        assertThat(replay.getBody().state()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void scheduledRequeryLoopResolvesDueUnknownPayment() {
        PaymentFlow flow = submitTimedOutPayment();
        UUID paymentId = flow.payment().paymentId();
        queryAnswer.set(new BillerResponse(null, "EC-POLL-1", "CONFIRMED", "Confirmed", false));
        // Make the planned first re-query due now; the @Scheduled loop must pick it up.
        jdbc.update(
                "UPDATE payments SET next_retry_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' "
                        + "WHERE id = ?",
                paymentId);

        awaitScheduledRetryResolved(paymentId);

        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED");
        assertThat(retryAttempts(paymentId)).isEqualTo(1);
        assertThat(retryScheduled(paymentId)).isFalse();
        assertThat(holdStatus(paymentId)).isEqualTo("CONVERTED");
    }

    @Test
    void threeUnknownRequeriesLeavePaymentAndHoldUnknownWithoutSchedulingAgain() {
        PaymentFlow flow = submitTimedOutPayment();
        UUID paymentId = flow.payment().paymentId();
        queryAnswer.set(new BillerResponse(null, null, "PENDING", "Still processing", false));

        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(retryScheduler.runNow(paymentId, attempt))
                    .isEqualTo(RetryCommand.Outcome.NO_ANSWER);
            if (attempt < 3) {
                assertThat(retryScheduled(paymentId)).isTrue();
            }
        }

        assertThat(paymentState(paymentId)).isEqualTo("UNKNOWN");
        assertThat(holdStatus(paymentId)).isEqualTo("ACTIVE");
        assertThat(retryScheduled(paymentId)).isFalse();
        assertThat(retryAttempts(paymentId)).isEqualTo(3);
        assertThat(ledgerCount(paymentId, "HOLD_RELEASED")).isZero();
        assertThat(balance(flow.token()).getBody().held()).isEqualByComparingTo(TOTAL);
    }

    private PaymentFlow submitTimedOutPayment() {
        return submitTimedOutPayment(null);
    }

    private PaymentFlow submitTimedOutPayment(String idempotencyKey) {
        String phone = "010" + String.format(
                "%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
        String password = "Strong-password-123";
        rest.postForEntity(
                "/auth/register",
                new RegisterRequest("Unknown Retry Customer", phone, phone + "@test.eg", password),
                Void.class);
        ResponseEntity<LoginResponse> login = rest.postForEntity(
                "/auth/login", new LoginRequest(phone, password), LoginResponse.class);
        String token = login.getBody().token();
        rest.exchange(
                "/wallet/topup",
                HttpMethod.POST,
                new HttpEntity<>(new TopUpRequest(new BigDecimal("500.00"), "card"), bearer(token, null)),
                TopUpResponse.class);

        ResponseEntity<PaymentResponse> paid = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE, AMOUNT, Map.of("meterNumber", "EL-1001")),
                        bearer(token, idempotencyKey)),
                PaymentResponse.class);
        return new PaymentFlow(token, paid.getStatusCode(), paid.getBody());
    }

    private void awaitScheduledRetryResolved(UUID paymentId) {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            if ("COMPLETED".equals(paymentState(paymentId))
                    && retryAttempts(paymentId) == 1
                    && !retryScheduled(paymentId)) {
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for retry", e);
            }
        }
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED");
        assertThat(retryAttempts(paymentId)).isEqualTo(1);
        assertThat(retryScheduled(paymentId)).isFalse();
    }

    private ResponseEntity<BalanceResponse> balance(String token) {
        return rest.exchange(
                "/wallet/balance", HttpMethod.GET, new HttpEntity<>(bearer(token, null)), BalanceResponse.class);
    }

    private UUID holdId(UUID paymentId) {
        return jdbc.queryForObject(
                "SELECT id FROM holds WHERE payment_id = ?", UUID.class, paymentId);
    }

    private String paymentState(UUID paymentId) {
        return jdbc.queryForObject(
                "SELECT state FROM payments WHERE id = ?", String.class, paymentId);
    }

    private String holdStatus(UUID paymentId) {
        return jdbc.queryForObject(
                "SELECT status FROM holds WHERE payment_id = ?", String.class, paymentId);
    }

    private boolean retryScheduled(UUID paymentId) {
        return jdbc.queryForObject(
                "SELECT next_retry_at IS NOT NULL FROM payments WHERE id = ?",
                Boolean.class,
                paymentId);
    }

    private int retryAttempts(UUID paymentId) {
        return jdbc.queryForObject(
                "SELECT retry_attempts FROM payments WHERE id = ?", Integer.class, paymentId);
    }

    private int ledgerCount(UUID paymentId, String entryType) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries WHERE payment_id = ? AND entry_type = ?",
                Integer.class,
                paymentId,
                entryType);
    }

    private List<Map<String, Object>> paymentLedger(UUID paymentId) {
        return jdbc.queryForList(
                "SELECT entry_type, amount FROM ledger_entries WHERE payment_id = ?",
                paymentId);
    }

    private static HttpHeaders bearer(String token) {
        return bearer(token, null);
    }

    private static HttpHeaders bearer(String token, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return headers;
    }

    private record PaymentFlow(
            String token, HttpStatusCode status, PaymentResponse payment) {
    }
}
