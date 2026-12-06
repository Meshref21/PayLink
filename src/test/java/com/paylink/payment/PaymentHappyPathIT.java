package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.payment.dto.BillInquiryRequest;
import com.paylink.payment.dto.BillInquiryResponse;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
 * End-to-end integration test for Task 2 (FR-8, FR-9, FR-12):
 * register -> top up -> inquire ElectroCo -> pay ElectroCo -> verify Completed,
 * wallet balances, transitions, ledger entries (hold -> convert -> fee income), and audit log.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PaymentHappyPathIT {

    private static final UUID ELECTRO_SERVICE =
            UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static HttpServer electroCoServer;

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
        electroCoServer.createContext("/api/electroco/payments", exchange -> {
            byte[] body = """
                    {"transactionId":"EC-TX-1001","referenceId":"REF","status":"CONFIRMED"}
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

    @DynamicPropertySource
    static void registerElectroCoUrl(DynamicPropertyRegistry registry) {
        registry.add(
                "paylink.billers.electroco.base-url",
                () -> "http://localhost:" + electroCoServer.getAddress().getPort());
    }

    @Test
    void happyPathElectroCoPaymentCompletesAndRecordsLedgerEntries() {
        String phone = "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
        String password = "Strong-password-123";

        ResponseEntity<Void> registered = rest.postForEntity(
                "/auth/register",
                new RegisterRequest("Sara Ali", phone, phone + "@test.eg", password),
                Void.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<LoginResponse> login = rest.postForEntity(
                "/auth/login",
                new LoginRequest(phone, password),
                LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = login.getBody().token();
        UUID userId = login.getBody().userId();

        ResponseEntity<TopUpResponse> topUp = rest.exchange(
                "/wallet/topup",
                HttpMethod.POST,
                new HttpEntity<>(new TopUpRequest(new BigDecimal("500.00"), "card"), bearer(token)),
                TopUpResponse.class);
        assertThat(topUp.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // 1. Bill inquiry (FR-8)
        ResponseEntity<BillInquiryResponse> inquiry = rest.exchange(
                "/api/payments/inquire",
                HttpMethod.POST,
                new HttpEntity<>(
                        new BillInquiryRequest(ELECTRO_SERVICE, null, Map.of("meterNumber", "EL-1001")),
                        bearer(token)),
                BillInquiryResponse.class);
        assertThat(inquiry.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inquiry.getBody().amount()).isEqualByComparingTo("250.50");
        assertThat(inquiry.getBody().fee()).isEqualByComparingTo("2.50");
        assertThat(inquiry.getBody().total()).isEqualByComparingTo("253.00");

        // 2. Pay bill (FR-9, FR-12)
        ResponseEntity<PaymentResponse> paid = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE,
                                new BigDecimal("250.50"),
                                Map.of("meterNumber", "EL-1001")),
                        bearer(token)),
                PaymentResponse.class);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        PaymentResponse paymentBody = paid.getBody();
        assertThat(paymentBody).isNotNull();
        assertThat(paymentBody.state()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(paymentBody.amount()).isEqualByComparingTo("250.50");
        assertThat(paymentBody.fee()).isEqualByComparingTo("2.50");
        assertThat(paymentBody.total()).isEqualByComparingTo("253.00");

        // 3. Wallet balance: 500.00 - 253.00 = 247.00 available, 0.00 held
        ResponseEntity<BalanceResponse> balance = rest.exchange(
                "/wallet/balance",
                HttpMethod.GET,
                new HttpEntity<>(bearer(token)),
                BalanceResponse.class);
        assertThat(balance.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(balance.getBody().available()).isEqualByComparingTo("247.00");
        assertThat(balance.getBody().held()).isEqualByComparingTo("0.00");

        // 4. State transition history: null -> INITIATED -> FUNDS_HELD -> SENT_TO_BILLER -> COMPLETED
        List<String> transitionStates = jdbc.queryForList(
                "SELECT to_state FROM payment_status_transitions WHERE payment_id = ? ORDER BY changed_at ASC",
                String.class,
                paymentBody.paymentId());
        assertThat(transitionStates).containsExactly(
                "INITIATED", "FUNDS_HELD", "SENT_TO_BILLER", "COMPLETED");

        // 5. Ledger entries for this payment: HOLD_PLACED (2), HOLD_CONVERTED (1), FEE_INCOME (1)
        List<Map<String, Object>> paymentLedger = jdbc.queryForList(
                "SELECT entry_type, balance_bucket, direction, amount, wallet_id "
                        + "FROM ledger_entries WHERE payment_id = ? ORDER BY created_at ASC",
                paymentBody.paymentId());
        assertThat(paymentLedger).hasSize(4);
        assertThat(paymentLedger)
                .extracting(row -> (String) row.get("entry_type"))
                .containsExactly("HOLD_PLACED", "HOLD_PLACED", "HOLD_CONVERTED", "FEE_INCOME");
        assertThat(paymentLedger.get(0).get("balance_bucket")).isEqualTo("AVAILABLE");
        assertThat(paymentLedger.get(0).get("direction")).isEqualTo("DEBIT");
        assertThat(paymentLedger.get(1).get("balance_bucket")).isEqualTo("HELD");
        assertThat(paymentLedger.get(1).get("direction")).isEqualTo("CREDIT");
        assertThat(paymentLedger.get(2).get("balance_bucket")).isEqualTo("HELD");
        assertThat(paymentLedger.get(2).get("direction")).isEqualTo("DEBIT");
        assertThat(paymentLedger.get(3).get("wallet_id")).isNull();
        assertThat(new BigDecimal(paymentLedger.get(3).get("amount").toString()))
                .isEqualByComparingTo("2.50");

        // 6. Audit record written
        Integer auditCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE entity_type = 'PAYMENT' AND entity_id = ?",
                Integer.class,
                paymentBody.referenceCode());
        assertThat(auditCount).isEqualTo(1);

        // 7. Insufficient funds returns 422 and leaves balance untouched
        ResponseEntity<Map> insufficient = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE,
                                new BigDecimal("250.50"),
                                Map.of("meterNumber", "EL-1001")),
                        bearer(token)),
                Map.class);
        assertThat(insufficient.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        ResponseEntity<BalanceResponse> balanceAfterFail = rest.exchange(
                "/wallet/balance",
                HttpMethod.GET,
                new HttpEntity<>(bearer(token)),
                BalanceResponse.class);
        assertThat(balanceAfterFail.getBody().available()).isEqualByComparingTo("247.00");
        assertThat(balanceAfterFail.getBody().held()).isEqualByComparingTo("0.00");
        assertThat(userId).isNotNull();
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }
}
