package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.CreateRefundRequestRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.payment.dto.RefundRequestResponse;
import com.paylink.payment.dto.ReviewRefundRequest;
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
 * End-to-end FR-27 integration test: customer requests a refund of a Completed payment,
 * Support Employee approves or rejects it, and approval credits the wallet with a REFUND
 * ledger entry, records the transition, refreshes idempotency, and writes audit rows.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "staff.support-phone=01999999992",
            "staff.support-password=Support-test-password-123"
        })
@Testcontainers
class CustomerRefundRequestIT {

    private static final UUID ELECTRO_SERVICE =
            UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final BigDecimal AMOUNT = new BigDecimal("250.50");
    private static final BigDecimal TOTAL = new BigDecimal("253.00");
    private static final String SUPPORT_PHONE = "01999999992";
    private static final String SUPPORT_PASSWORD = "Support-test-password-123";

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
                    {"transactionId":"EC-TX-REFUND","referenceId":"REF","status":"CONFIRMED"}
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
    void approvedRefundRequestMovesCompletedPaymentToRefundedAndCreditsWallet() {
        String idempotencyKey = "refund-flow-" + UUID.randomUUID();
        CustomerFlow flow = registerCustomerAndPay(idempotencyKey);
        UUID paymentId = flow.payment().paymentId();

        ResponseEntity<RefundRequestResponse> requested = rest.exchange(
                "/api/payments/" + paymentId + "/refund-requests",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateRefundRequestRequest("Charged twice"),
                        bearer(flow.token())),
                RefundRequestResponse.class);
        assertThat(requested.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        RefundRequestResponse request = requested.getBody();
        assertThat(request).isNotNull();
        assertThat(request.status()).isEqualTo(RefundRequestStatus.PENDING);
        assertThat(request.reason()).isEqualTo("Charged twice");
        assertThat(request.referenceCode()).isEqualTo(flow.payment().referenceCode());
        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED");
        assertThat(balance(flow.token()).available()).isEqualByComparingTo("247.00");

        ResponseEntity<LoginResponse> supportLogin = rest.postForEntity(
                "/auth/login",
                new LoginRequest(SUPPORT_PHONE, SUPPORT_PASSWORD),
                LoginResponse.class);
        assertThat(supportLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        String supportToken = supportLogin.getBody().token();
        UUID supportId = supportLogin.getBody().userId();

        ResponseEntity<Map> customerSupportCall = rest.exchange(
                "/api/support/refund-requests?status=PENDING",
                HttpMethod.GET,
                new HttpEntity<>(bearer(flow.token())),
                Map.class);
        assertThat(customerSupportCall.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<RefundRequestResponse[]> queue = rest.exchange(
                "/api/support/refund-requests?status=PENDING",
                HttpMethod.GET,
                new HttpEntity<>(bearer(supportToken)),
                RefundRequestResponse[].class);
        assertThat(queue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(queue.getBody())
                .extracting(RefundRequestResponse::id)
                .contains(request.id());

        ResponseEntity<RefundRequestResponse> approved = rest.exchange(
                "/api/support/refund-requests/" + request.id() + "/approve",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ReviewRefundRequest("Verified with customer"),
                        bearer(supportToken)),
                RefundRequestResponse.class);
        assertThat(approved.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(approved.getBody().status()).isEqualTo(RefundRequestStatus.APPROVED);
        assertThat(approved.getBody().reviewedBy()).isEqualTo(supportId);
        assertThat(approved.getBody().reviewNote()).isEqualTo("Verified with customer");

        assertThat(paymentState(paymentId)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForList(
                "SELECT to_state FROM payment_status_transitions "
                        + "WHERE payment_id = ? ORDER BY changed_at ASC",
                String.class,
                paymentId)).containsExactly(
                        "INITIATED", "FUNDS_HELD", "SENT_TO_BILLER", "COMPLETED", "REFUNDED");

        BalanceResponse restored = balance(flow.token());
        assertThat(restored.available()).isEqualByComparingTo("500.00");
        assertThat(restored.held()).isEqualByComparingTo("0.00");

        List<Map<String, Object>> refunds = jdbc.queryForList(
                "SELECT balance_bucket, direction, amount FROM ledger_entries "
                        + "WHERE payment_id = ? AND entry_type = 'REFUND'",
                paymentId);
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0).get("balance_bucket")).isEqualTo("AVAILABLE");
        assertThat(refunds.get(0).get("direction")).isEqualTo("CREDIT");
        assertThat(new BigDecimal(refunds.get(0).get("amount").toString()))
                .isEqualByComparingTo(TOTAL);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'REFUND_REQUESTED' "
                        + "AND entity_id = ?",
                Integer.class,
                flow.payment().referenceCode())).isEqualTo(1);
        Map<String, Object> refundAudit = jdbc.queryForMap(
                "SELECT who, why FROM audit_log WHERE action = 'PAYMENT_REFUNDED' "
                        + "AND entity_id = ?",
                flow.payment().referenceCode());
        assertThat(refundAudit.get("who")).isEqualTo("support:" + supportId);
        assertThat(refundAudit.get("why").toString())
                .contains("Charged twice")
                .contains("Verified with customer");

        ResponseEntity<PaymentResponse> replay = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE, AMOUNT, Map.of("meterNumber", "EL-1001")),
                        bearer(flow.token(), idempotencyKey)),
                PaymentResponse.class);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getBody().state()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void rejectedRefundRequestLeavesPaymentCompletedAndDoesNotCreditWallet() {
        CustomerFlow flow = registerCustomerAndPay("refund-reject-" + UUID.randomUUID());
        UUID paymentId = flow.payment().paymentId();

        RefundRequestResponse request = rest.exchange(
                "/api/payments/" + paymentId + "/refund-requests",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateRefundRequestRequest("Changed my mind"),
                        bearer(flow.token())),
                RefundRequestResponse.class).getBody();
        assertThat(request).isNotNull();

        LoginResponse support = rest.postForEntity(
                "/auth/login",
                new LoginRequest(SUPPORT_PHONE, SUPPORT_PASSWORD),
                LoginResponse.class).getBody();
        ResponseEntity<RefundRequestResponse> rejected = rest.exchange(
                "/api/support/refund-requests/" + request.id() + "/reject",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ReviewRefundRequest("Not eligible"),
                        bearer(support.token())),
                RefundRequestResponse.class);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rejected.getBody().status()).isEqualTo(RefundRequestStatus.REJECTED);
        assertThat(rejected.getBody().reviewNote()).isEqualTo("Not eligible");

        assertThat(paymentState(paymentId)).isEqualTo("COMPLETED");
        assertThat(balance(flow.token()).available()).isEqualByComparingTo("247.00");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries "
                        + "WHERE payment_id = ? AND entry_type = 'REFUND'",
                Integer.class,
                paymentId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'REFUND_REQUEST_REJECTED' "
                        + "AND entity_id = ?",
                Integer.class,
                flow.payment().referenceCode())).isEqualTo(1);
    }

    private CustomerFlow registerCustomerAndPay(String idempotencyKey) {
        String phone =
                "010" + String.format(
                        "%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
        String password = "Strong-password-123";
        rest.postForEntity(
                "/auth/register",
                new RegisterRequest("Refund Customer", phone, phone + "@test.eg", password),
                Void.class);
        LoginResponse login = rest.postForEntity(
                "/auth/login",
                new LoginRequest(phone, password),
                LoginResponse.class).getBody();
        rest.exchange(
                "/wallet/topup",
                HttpMethod.POST,
                new HttpEntity<>(
                        new TopUpRequest(new BigDecimal("500.00"), "card"),
                        bearer(login.token())),
                TopUpResponse.class);
        ResponseEntity<PaymentResponse> paid = rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE, AMOUNT, Map.of("meterNumber", "EL-1001")),
                        bearer(login.token(), idempotencyKey)),
                PaymentResponse.class);
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(paid.getBody().state()).isEqualTo(PaymentStatus.COMPLETED);
        return new CustomerFlow(login.token(), paid.getBody());
    }

    private String paymentState(UUID paymentId) {
        return jdbc.queryForObject(
                "SELECT state FROM payments WHERE id = ?", String.class, paymentId);
    }

    private BalanceResponse balance(String token) {
        return rest.exchange(
                "/wallet/balance",
                HttpMethod.GET,
                new HttpEntity<>(bearer(token)),
                BalanceResponse.class).getBody();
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

    private record CustomerFlow(String token, PaymentResponse payment) {}
}
