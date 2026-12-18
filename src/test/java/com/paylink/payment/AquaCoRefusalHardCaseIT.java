package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.notification.NotificationDeliveryService;
import com.paylink.notification.NotificationGateway;
import com.paylink.wallet.BalanceResponse;
import com.paylink.wallet.TopUpResponse;
import com.paylink.wallet.TopUpRequest;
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
import org.springframework.boot.test.mock.mockito.MockBean;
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
 * Hard Case #3 integration test (FR-12, FR-22, brief section 2.7):
 * AquaCo refuses the payment with an error code, and the system responds by
 * - failing the payment and refunding it (FAILED -> REFUNDED, hold released),
 * - crediting the wallet back to its pre-payment balance,
 * - queueing an SMS (and push) notification that states the clear refusal reason.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AquaCoRefusalHardCaseIT {

  private static final UUID AQUA_SERVICE =
      UUID.fromString("20000000-0000-0000-0000-000000000002");

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  private static HttpServer aquaCoServer;

  @Autowired private TestRestTemplate rest;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PaymentOutboxPublisher outboxPublisher;
  @Autowired private NotificationDeliveryService notificationDeliveryService;

  @MockBean private NotificationGateway notificationGateway;

  @BeforeAll
  static void startMockAquaCoServer() throws IOException {
    aquaCoServer = HttpServer.create(new InetSocketAddress(0), 0);
    // SOAP-style XML over HTTP, per the AquaCo contract.
    aquaCoServer.createContext("/aquaco/inquiry", exchange -> {
      exchange.getRequestBody().readAllBytes(); // drain the XML request
      byte[] body = """
          <AquaCoInquiryResponse><amountDue>150.00</amountDue><currency>EGP</currency></AquaCoInquiryResponse>
          """.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/xml");
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    aquaCoServer.createContext("/aquaco/pay", exchange -> {
      exchange.getRequestBody().readAllBytes(); // drain the XML request
      // AquaCo refuses with an error code (hard case 3).
      byte[] body = """
          <AquaCoPaymentResponse><accountNumber>123456</accountNumber><transactionId>AQ-TX-REFUSED</transactionId><status>REJECTED</status><amountPaid>0.00</amountPaid><amountDue>150.00</amountDue></AquaCoPaymentResponse>
          """.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/xml");
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    aquaCoServer.start();
  }

  @AfterAll
  static void stopMockAquaCoServer() {
    if (aquaCoServer != null) {
      aquaCoServer.stop(0);
    }
  }

  @DynamicPropertySource
  static void registerAquaCoUrl(DynamicPropertyRegistry registry) {
    registry.add(
        "paylink.billers.aquaco.base-url",
        () -> "http://localhost:" + aquaCoServer.getAddress().getPort());
  }

  @Test
  void hardCase3AquaCoRefusalFailsRefundsAndNotifiesWithAClearReason() {
    String token = registerAndTopUp("500.00");
    String idempotencyKey = "idem-aqua-" + UUID.randomUUID();
    CreatePaymentRequest request = new CreatePaymentRequest(
        AQUA_SERVICE, new BigDecimal("150.00"), Map.of("accountNumber", "123456"));

    // 1. The payment goes through the whole flow and comes back refunded.
    ResponseEntity<PaymentResponse> response = rest.exchange(
        "/api/payments",
        HttpMethod.POST,
        new HttpEntity<>(request, bearerWithKey(token, idempotencyKey)),
        PaymentResponse.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().state()).isEqualTo(PaymentStatus.REFUNDED);

    // 2. The hold is released: the wallet is back to its full top-up (nothing spent).
    ResponseEntity<BalanceResponse> balance = rest.exchange(
        "/wallet/balance", HttpMethod.GET, new HttpEntity<>(bearer(token)), BalanceResponse.class);
    assertThat(balance.getBody().available()).isEqualByComparingTo("500.00");

    // 3. The payment record shows the full legal path: FAILED then terminal REFUNDED.
    UUID paymentId = UUID.fromString(jdbc.queryForObject(
        "SELECT id FROM payments WHERE idempotency_key = ?", String.class, idempotencyKey));
    String state = jdbc.queryForObject(
        "SELECT state FROM payments WHERE idempotency_key = ?", String.class, idempotencyKey);
    assertThat(state).isEqualTo("REFUNDED");
    List<String> transitions = jdbc.queryForList(
        "SELECT to_state FROM payment_status_transitions WHERE payment_id = ? ORDER BY changed_at",
        String.class, paymentId);
    assertThat(transitions).containsSubsequence("SENT_TO_BILLER", "FAILED", "REFUNDED");

    // 4. The outbox event fans out; notifications are queued with the refusal reason.
    outboxPublisher.publishPendingEvents();
    notificationDeliveryService.dispatchForPayment(paymentId);

    List<Map<String, Object>> notifications = jdbc.queryForList(
        "SELECT channel, event_type, content FROM notifications WHERE payment_id = ?",
        paymentId);
    assertThat(notifications).hasSize(2); // SMS + PUSH (FR-22)
    assertThat(notifications)
        .allSatisfy(row -> {
          assertThat(row.get("event_type")).isEqualTo("FAILED");
          assertThat((String) row.get("content")).contains("Payment was refused");
        });
    assertThat(notifications)
        .anySatisfy(row -> assertThat(row.get("channel")).isEqualTo("SMS"));
    assertThat(notifications)
        .anySatisfy(row -> assertThat(row.get("channel")).isEqualTo("PUSH"));
  }

  // ---- helpers (same flow as the other hard-case ITs) ----

  private String registerAndTopUp(String amount) {
    String phone = "010" + String.format("%09d", Math.abs(UUID.randomUUID().hashCode()) % 1_000_000_000);
    rest.exchange(
        "/auth/register",
        HttpMethod.POST,
        new HttpEntity<>(new RegisterRequest("Sara Hassan", phone, phone + "@mail.com",
            "secret123"), jsonHeaders()),
        String.class);
    ResponseEntity<LoginResponse> login = rest.exchange(
        "/auth/login",
        HttpMethod.POST,
        new HttpEntity<>(new com.paylink.account.LoginRequest(phone, "secret123"), jsonHeaders()),
        LoginResponse.class);
    String token = login.getBody().token();

    rest.exchange(
        "/wallet/topup",
        HttpMethod.POST,
        new HttpEntity<>(
            new com.paylink.wallet.TopUpRequest(new BigDecimal(amount), "simulated card"),
            bearer(token)),
        TopUpResponse.class);
    return token;
  }

  private static HttpHeaders jsonHeaders() {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    return headers;
  }

  private static HttpHeaders bearer(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    return headers;
  }

  private static HttpHeaders bearerWithKey(String token, String idempotencyKey) {
    HttpHeaders headers = bearer(token);
    headers.set("Idempotency-Key", idempotencyKey);
    return headers;
  }
}
