package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.wallet.BalanceResponse;
import com.paylink.wallet.TopUpRequest;
import com.paylink.wallet.TopUpResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Hard Case #1 integration test (FR-10):
 * - Same Idempotency-Key + same params -> returns original result, charges wallet once, calls biller once.
 * - Same Idempotency-Key + different params -> returns 409 Conflict.
 * - Rolled-back hold rolls back the idempotency key so retry after top-up succeeds.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class IdempotencyHardCaseIT {

    private static final UUID ELECTRO_SERVICE =
            UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static HttpServer electroCoServer;
    private static final AtomicInteger electroCoPayCalls = new AtomicInteger();

    @Autowired private TestRestTemplate rest;
    @Autowired private JdbcTemplate jdbc;

    @BeforeAll
    static void startMockElectroCoServer() throws IOException {
        electroCoServer = HttpServer.create(new InetSocketAddress(0), 0);
        electroCoServer.createContext("/api/electroco/bills/EL-1001", exchange -> {
            byte[] body = """
                    {"meterNumber":"EL-1001","customerName":"Ahmed Hassan","amountDue":250.50,"currency":"EGP","status":"UNPAID"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        electroCoServer.createContext("/api/electroco/bills/EL-1002", exchange -> {
            byte[] body = """
                    {"meterNumber":"EL-1002","customerName":"Mona Adel","amountDue":120.00,"currency":"EGP","status":"UNPAID"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        electroCoServer.createContext("/api/electroco/payments", exchange -> {
            electroCoPayCalls.incrementAndGet();
            byte[] body = """
                    {"transactionId":"EC-TX-IDEM","referenceId":"REF","status":"CONFIRMED"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        electroCoServer.start();
    }

    @AfterAll
    static void stopMockElectroCoServer() {
        if (electroCoServer != null) {
            electroCoServer.stop(0);
        }
    }

    @BeforeEach
    void resetCallCounter() {
        electroCoPayCalls.set(0);
    }

    @DynamicPropertySource
    static void registerElectroCoUrl(DynamicPropertyRegistry registry) {
        registry.add(
                "paylink.billers.electroco.base-url",
                () -> "http://localhost:" + electroCoServer.getAddress().getPort());
    }

    @Test
    void hardCase1DuplicateRequestChargesOnceAndRejectsMismatchedParamsWith409() {
        String token = registerAndTopUp("500.00");
        String idempotencyKey = "idem-" + UUID.randomUUID();
        CreatePaymentRequest request = new CreatePaymentRequest(
                ELECTRO_SERVICE, new BigDecimal("250.50"), Map.of("meterNumber", "EL-1001"));

        // 1. First request succeeds
        ResponseEntity<PaymentResponse> first = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(request, bearerWithKey(token, idempotencyKey)),
                PaymentResponse.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        PaymentResponse firstBody = first.getBody();
        assertThat(firstBody).isNotNull();
        assertThat(firstBody.state()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(electroCoPayCalls.get()).isEqualTo(1);

        // 2. Duplicate retry with identical key + params returns exact original result
        ResponseEntity<PaymentResponse> duplicate = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(request, bearerWithKey(token, idempotencyKey)),
                PaymentResponse.class);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(duplicate.getBody()).isEqualTo(firstBody);
        assertThat(electroCoPayCalls.get()).isEqualTo(1);

        // Only 1 payment and 1 hold in DB; wallet charged once (500.00 - 253.00 = 247.00)
        Integer paymentCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE idempotency_key = ?",
                Integer.class,
                idempotencyKey);
        assertThat(paymentCount).isEqualTo(1);
        ResponseEntity<BalanceResponse> balance = rest.exchange(
                "/wallet/balance", HttpMethod.GET, new HttpEntity<>(bearer(token)), BalanceResponse.class);
        assertThat(balance.getBody().available()).isEqualByComparingTo("247.00");

        // 3. Same key with different parameters (different meterNumber / amount) -> 409 Conflict
        CreatePaymentRequest changed = new CreatePaymentRequest(
                ELECTRO_SERVICE, new BigDecimal("120.00"), Map.of("meterNumber", "EL-1002"));
        ResponseEntity<Map> conflict = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(changed, bearerWithKey(token, idempotencyKey)),
                Map.class);
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(electroCoPayCalls.get()).isEqualTo(1);
    }

    @Test
    void rolledBackHoldAlsoRollsBackIdempotencyKeySoRetryAfterTopUpSucceeds() {
        String token = registerAndTopUp("100.00");
        String idempotencyKey = "idem-rollback-" + UUID.randomUUID();
        CreatePaymentRequest request = new CreatePaymentRequest(
                ELECTRO_SERVICE, new BigDecimal("250.50"), Map.of("meterNumber", "EL-1001"));

        // 1. Fails due to insufficient funds -> hold + idempotency key roll back
        ResponseEntity<Map> insufficient = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(request, bearerWithKey(token, idempotencyKey)),
                Map.class);
        assertThat(insufficient.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(electroCoPayCalls.get()).isEqualTo(0);

        Integer keyCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM idempotency_keys WHERE idempotency_key = ?",
                Integer.class,
                idempotencyKey);
        assertThat(keyCount).isEqualTo(0);

        // 2. Top up and retry with the same Idempotency-Key -> succeeds
        rest.exchange(
                "/wallet/topup",
                HttpMethod.POST,
                new HttpEntity<>(new TopUpRequest(new BigDecimal("200.00"), "card"), bearer(token)),
                TopUpResponse.class);

        ResponseEntity<PaymentResponse> retry = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(request, bearerWithKey(token, idempotencyKey)),
                PaymentResponse.class);
        assertThat(retry.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(retry.getBody().state()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(electroCoPayCalls.get()).isEqualTo(1);
    }

    private String registerAndTopUp(String initialTopUp) {
        String phone = "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
        String password = "Strong-password-123";
        rest.postForEntity(
                "/auth/register",
                new RegisterRequest("Idem Customer", phone, phone + "@test.eg", password),
                Void.class);
        ResponseEntity<LoginResponse> login = rest.postForEntity(
                "/auth/login", new LoginRequest(phone, password), LoginResponse.class);
        String token = login.getBody().token();
        rest.exchange(
                "/wallet/topup",
                HttpMethod.POST,
                new HttpEntity<>(new TopUpRequest(new BigDecimal(initialTopUp), "card"), bearer(token)),
                TopUpResponse.class);
        return token;
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private static HttpHeaders bearerWithKey(String token, String idempotencyKey) {
        HttpHeaders headers = bearer(token);
        headers.set("Idempotency-Key", idempotencyKey);
        return headers;
    }
}
