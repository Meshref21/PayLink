package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.AgentRegisterRequest;
import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.wallet.BalanceResponse;
import com.paylink.wallet.TopUpRequest;
import com.paylink.wallet.TopUpResponse;
import com.sun.net.httpserver.HttpExchange;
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
 * End-to-end tests for Wave 5 FR-17: an agent earns 40% of the service fee, credited to the
 * agent's own wallet as a COMMISSION ledger entry, only when the payment reaches COMPLETED.
 * Customer payments, refused payments and zero-fee payments must never write commission rows.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AgentCommissionIntegrationTest {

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
        electroCoServer.createContext("/api/electroco/bills/EL-1001", exchange ->
                respondJson(exchange, 200, """
                        {"meterNumber":"EL-1001","customerName":"Ahmed Hassan","amountDue":250.50,"currency":"EGP","status":"UNPAID"}
                        """));
        electroCoServer.createContext("/api/electroco/bills/EL-1002", exchange ->
                respondJson(exchange, 200, """
                        {"meterNumber":"EL-1002","customerName":"Mona Adel","amountDue":100.00,"currency":"EGP","status":"UNPAID"}
                        """));
        electroCoServer.createContext("/api/electroco/payments", exchange -> {
            String requestBody = new String(
                    exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (requestBody.contains("EL-1002")) {
                respondJson(exchange, 422, "{\"message\":\"Amount above bill\"}");
                return;
            }
            respondJson(exchange, 200, """
                    {"transactionId":"EC-TX-COMM","referenceId":"REF","status":"CONFIRMED"}
                    """);
        });
        electroCoServer.start();
    }

    private static void respondJson(HttpExchange exchange, int status, String json)
            throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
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
    void agentSyncCompletionCreditsCommissionToAgentWalletAndAudits() {
        Session agent = registerAgentAndTopUp("500.00");

        ResponseEntity<PaymentResponse> paid = payElectro(agent, "EL-1001", "250.50");
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        PaymentResponse payment = paid.getBody();
        assertThat(payment).isNotNull();
        assertThat(payment.state()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(payment.fee()).isEqualByComparingTo("2.50");
        assertThat(payment.total()).isEqualByComparingTo("253.00");

        // 500.00 - 253.00 total + 1.00 commission (40% of the 2.50 fee) = 248.00
        BalanceResponse balance = balanceOf(agent.token());
        assertThat(balance.available()).isEqualByComparingTo("248.00");
        assertThat(balance.held()).isEqualByComparingTo("0.00");

        UUID agentWalletId = jdbc.queryForObject(
                "SELECT id FROM wallets WHERE user_id = ?", UUID.class, agent.userId());
        List<Map<String, Object>> commissionRows = jdbc.queryForList(
                "SELECT wallet_id, balance_bucket, direction, amount FROM ledger_entries "
                        + "WHERE payment_id = ? AND entry_type = 'COMMISSION'",
                payment.paymentId());
        assertThat(commissionRows).hasSize(1);
        Map<String, Object> commission = commissionRows.get(0);
        assertThat(commission.get("wallet_id")).isEqualTo(agentWalletId);
        assertThat(commission.get("balance_bucket")).isEqualTo("AVAILABLE");
        assertThat(commission.get("direction")).isEqualTo("CREDIT");
        assertThat(new BigDecimal(commission.get("amount").toString()))
                .isEqualByComparingTo("1.00");

        Integer auditCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'COMMISSION_CREDITED' "
                        + "AND entity_type = 'PAYMENT' AND entity_id = ?",
                Integer.class,
                payment.referenceCode());
        assertThat(auditCount).isEqualTo(1);
        String auditWho = jdbc.queryForObject(
                "SELECT who FROM audit_log WHERE action = 'COMMISSION_CREDITED' "
                        + "AND entity_id = ?",
                String.class,
                payment.referenceCode());
        assertThat(auditWho).isEqualTo("agent:" + agent.userId());
    }

    @Test
    void customerSyncCompletionCreditsNoCommission() {
        Session customer = registerCustomerAndTopUp("500.00");

        ResponseEntity<PaymentResponse> paid = payElectro(customer, "EL-1001", "250.50");
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        PaymentResponse payment = paid.getBody();
        assertThat(payment).isNotNull();
        assertThat(payment.state()).isEqualTo(PaymentStatus.COMPLETED);

        BalanceResponse balance = balanceOf(customer.token());
        assertThat(balance.available()).isEqualByComparingTo("247.00");
        assertThat(balance.held()).isEqualByComparingTo("0.00");

        Integer commissionRows = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries "
                        + "WHERE payment_id = ? AND entry_type = 'COMMISSION'",
                Integer.class,
                payment.paymentId());
        assertThat(commissionRows).isZero();
        Integer commissionAudits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'COMMISSION_CREDITED' "
                        + "AND entity_id = ?",
                Integer.class,
                payment.referenceCode());
        assertThat(commissionAudits).isZero();
    }

    @Test
    void refusedAgentPaymentCreditsNoCommissionAndReleasesHold() {
        Session agent = registerAgentAndTopUp("500.00");

        ResponseEntity<PaymentResponse> paid = payElectro(agent, "EL-1002", "100.00");
        assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        PaymentResponse payment = paid.getBody();
        assertThat(payment).isNotNull();
        // A refused payment is refunded end-to-end: terminal REFUNDED (Wave 5 Task 3).
        assertThat(payment.state()).isEqualTo(PaymentStatus.REFUNDED);

        BalanceResponse balance = balanceOf(agent.token());
        assertThat(balance.available()).isEqualByComparingTo("500.00");
        assertThat(balance.held()).isEqualByComparingTo("0.00");

        List<String> transitions = jdbc.queryForList(
                "SELECT to_state FROM payment_status_transitions "
                        + "WHERE payment_id = ? ORDER BY changed_at ASC",
                String.class,
                payment.paymentId());
        assertThat(transitions).containsExactly(
                "INITIATED", "FUNDS_HELD", "SENT_TO_BILLER", "FAILED", "REFUNDED");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM holds WHERE payment_id = ?",
                String.class,
                payment.paymentId())).isEqualTo("RELEASED");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries "
                        + "WHERE payment_id = ? AND entry_type = 'HOLD_RELEASED'",
                Integer.class,
                payment.paymentId())).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'PAYMENT_REFUNDED' "
                        + "AND entity_id = ?",
                Integer.class,
                payment.referenceCode())).isEqualTo(1);

        Integer commissionRows = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ledger_entries "
                        + "WHERE payment_id = ? AND entry_type = 'COMMISSION'",
                Integer.class,
                payment.paymentId());
        assertThat(commissionRows).isZero();
        Integer commissionAudits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'COMMISSION_CREDITED' "
                        + "AND entity_id = ?",
                Integer.class,
                payment.referenceCode());
        assertThat(commissionAudits).isZero();
    }

    @Test
    void agentCommissionFollowsConfiguredRate() {
        try {
            jdbc.update(
                    "UPDATE configuration_settings SET setting_value = '0.30' "
                            + "WHERE setting_key = 'commission.agent.percentage'");
            Session agent = registerAgentAndTopUp("500.00");

            ResponseEntity<PaymentResponse> paid = payElectro(agent, "EL-1001", "250.50");
            assertThat(paid.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            PaymentResponse payment = paid.getBody();
            assertThat(payment).isNotNull();
            assertThat(payment.state()).isEqualTo(PaymentStatus.COMPLETED);

            BigDecimal commissionAmount = jdbc.queryForObject(
                    "SELECT amount FROM ledger_entries "
                            + "WHERE payment_id = ? AND entry_type = 'COMMISSION'",
                    BigDecimal.class,
                    payment.paymentId());
            assertThat(commissionAmount).isEqualByComparingTo("0.75");
            assertThat(balanceOf(agent.token()).available()).isEqualByComparingTo("247.75");
        } finally {
            jdbc.update(
                    "UPDATE configuration_settings SET setting_value = '0.40' "
                            + "WHERE setting_key = 'commission.agent.percentage'");
        }
    }

    private ResponseEntity<PaymentResponse> payElectro(Session session, String meter, String amount) {
        return rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreatePaymentRequest(
                                ELECTRO_SERVICE,
                                new BigDecimal(amount),
                                Map.of("meterNumber", meter)),
                        bearer(session.token())),
                PaymentResponse.class);
    }

    private Session registerAgentAndTopUp(String amount) {
        String phone = uniquePhone();
        String password = "Strong-password-123";
        String agentCode = "AG-" + UUID.randomUUID().toString().substring(0, 8);
        ResponseEntity<Void> registered = rest.postForEntity(
                "/auth/register/agent",
                new AgentRegisterRequest(
                        "Commission Agent", phone, phone + "@test.eg", password, agentCode),
                Void.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return loginAndTopUp(phone, password, amount);
    }

    private Session registerCustomerAndTopUp(String amount) {
        String phone = uniquePhone();
        String password = "Strong-password-123";
        ResponseEntity<Void> registered = rest.postForEntity(
                "/auth/register",
                new RegisterRequest("Commission Customer", phone, phone + "@test.eg", password),
                Void.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return loginAndTopUp(phone, password, amount);
    }

    private Session loginAndTopUp(String phone, String password, String amount) {
        ResponseEntity<LoginResponse> login = rest.postForEntity(
                "/auth/login", new LoginRequest(phone, password), LoginResponse.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = login.getBody().token();
        ResponseEntity<TopUpResponse> topUp = rest.exchange(
                "/wallet/topup",
                HttpMethod.POST,
                new HttpEntity<>(
                        new TopUpRequest(new BigDecimal(amount), "card"), bearer(token)),
                TopUpResponse.class);
        assertThat(topUp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return new Session(token, login.getBody().userId());
    }

    private BalanceResponse balanceOf(String token) {
        ResponseEntity<BalanceResponse> response = rest.exchange(
                "/wallet/balance",
                HttpMethod.GET,
                new HttpEntity<>(bearer(token)),
                BalanceResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private static String uniquePhone() {
        return "010" + String.format(
                "%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private record Session(String token, UUID userId) {}
}
