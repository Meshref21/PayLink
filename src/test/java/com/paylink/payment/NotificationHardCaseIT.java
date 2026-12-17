package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.notification.NotificationChannel;
import com.paylink.notification.NotificationDeliveryService;
import com.paylink.notification.NotificationGateway;
import com.paylink.notification.PaymentNotificationListener;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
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
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NotificationHardCaseIT {

  private static final UUID ELECTRO_SERVICE =
      UUID.fromString("20000000-0000-0000-0000-000000000001");

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  private static HttpServer electroCoServer;
  private static final AtomicInteger paymentCalls = new AtomicInteger();

  @Autowired private TestRestTemplate rest;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private PaymentOutboxPublisher outboxPublisher;
  @Autowired private NotificationDeliveryService notificationDeliveryService;
  @Autowired private PaymentNotificationListener notificationListener;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private PaymentRepository payments;
  @Autowired private PaymentStatusChangeRecorder statusChanges;
  @Autowired private PlatformTransactionManager transactionManager;

  @MockitoBean private NotificationGateway notificationGateway;

  @BeforeAll
  static void startMockElectroCoServer() throws IOException {
    electroCoServer = HttpServer.create(new InetSocketAddress(0), 0);
    electroCoServer.createContext("/api/electroco/bills/EL-1001", exchange -> {
      byte[] body =
          """
          {"meterNumber":"EL-1001","customerName":"Test Customer","amountDue":250.50,"currency":"EGP","status":"UNPAID"}
          """
              .getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    electroCoServer.createContext("/api/electroco/payments", exchange -> {
      int call = paymentCalls.incrementAndGet();
      String response =
          call == 1
              ? """
                {"transactionId":"EC-TX-1","referenceId":"REF-1","status":"CONFIRMED"}
                """
              : """
                {"transactionId":"EC-TX-2","referenceId":"REF-2","status":"DECLINED"}
                """;
      byte[] body = response.getBytes(StandardCharsets.UTF_8);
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
  void paymentCompletesWhenNotificationConsumerFailsAndRetriesAfterRecovery() throws Exception {
    jdbc.update(
        "UPDATE message_templates SET active = FALSE "
            + "WHERE event_type = 'COMPLETED' AND channel = 'SMS'");
    doThrow(new IllegalStateException("SMS provider unavailable"))
        .when(notificationGateway)
        .send(eq(NotificationChannel.SMS), anyString(), isNull(), anyString());

    String token = registerAndTopUp();
    ResponseEntity<PaymentResponse> completed =
        pay(token, "notify-completed-" + UUID.randomUUID());

    assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(completed.getBody().state()).isEqualTo(PaymentStatus.COMPLETED);
    UUID paymentId = completed.getBody().paymentId();
    outboxPublisher.publishPendingEvents();
    Map<String, Object> pendingEvent = completedEvent(paymentId);
    UUID eventId = (UUID) pendingEvent.get("id");
    assertThat(pendingEvent.get("published_at")).isNull();
    assertThat(((Number) pendingEvent.get("attempt_count")).intValue()).isPositive();
    assertThat(receiptCount(eventId, "reconciliation")).isEqualTo(1);

    jdbc.update(
        "UPDATE message_templates SET active = TRUE "
            + "WHERE event_type = 'COMPLETED' AND channel = 'SMS'");
    outboxPublisher.publishPendingEvents();
    assertThat(completedEvent(paymentId).get("published_at")).isNotNull();
    assertThat(receiptCount(eventId, "reconciliation")).isEqualTo(1);
    notificationDeliveryService.dispatchForPayment(paymentId);
    String eventPayload =
        jdbc.queryForObject(
            "SELECT payload FROM payment_event_outbox WHERE id = ?", String.class, eventId);
    notificationListener.consume(
        objectMapper.readValue(eventPayload, PaymentStatusChangedEvent.class));
    assertThat(notificationsFor(paymentId)).hasSize(2);

    List<Map<String, Object>> completedNotifications = notificationsFor(paymentId);
    assertThat(completedNotifications).hasSize(2);
    assertThat(completedNotifications)
        .filteredOn(row -> row.get("channel").equals("SMS"))
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.get("status")).isEqualTo("UNDELIVERED");
              assertThat(row.get("retry_count")).isEqualTo(3);
              assertThat(row.get("content").toString())
                  .contains(completed.getBody().referenceCode(), "253.00");
            });
    assertThat(completedNotifications)
        .filteredOn(row -> row.get("channel").equals("PUSH"))
        .singleElement()
        .extracting(row -> row.get("status"))
        .isEqualTo("DELIVERED");
    verify(notificationGateway, times(4))
        .send(eq(NotificationChannel.SMS), anyString(), isNull(), anyString());
    verify(notificationGateway, times(1))
        .send(eq(NotificationChannel.PUSH), anyString(), anyString(), anyString());

    doNothing()
        .when(notificationGateway)
        .send(eq(NotificationChannel.SMS), anyString(), isNull(), anyString());
    ResponseEntity<PaymentResponse> failed =
        pay(token, "notify-failed-" + UUID.randomUUID());

    assertThat(failed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    // Refused payments are refunded to terminal REFUNDED; the customer is still notified
    // with the "failed" message (Wave 5 Task 3, Option A).
    assertThat(failed.getBody().state()).isEqualTo(PaymentStatus.REFUNDED);
    outboxPublisher.publishPendingEvents();
    notificationDeliveryService.dispatchForPayment(failed.getBody().paymentId());
    List<Map<String, Object>> failedNotifications = notificationsFor(failed.getBody().paymentId());
    assertThat(failedNotifications).hasSize(2);
    assertThat(failedNotifications)
        .allSatisfy(row -> assertThat(row.get("status")).isEqualTo("DELIVERED"));
    assertThat(failedNotifications)
        .filteredOn(row -> row.get("channel").equals("SMS"))
        .singleElement()
        .satisfies(
            row ->
                assertThat(row.get("content").toString())
                    .contains(failed.getBody().referenceCode(), "declined"));

    long outboxCount = jdbc.queryForObject("SELECT count(*) FROM payment_event_outbox", Long.class);
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    assertThatThrownBy(
            () ->
                transaction.executeWithoutResult(
                    status -> {
                      var managed = payments.findByIdForUpdate(paymentId).orElseThrow();
                      managed.refund();
                      payments.saveAndFlush(managed);
                      statusChanges.record(
                          managed,
                          PaymentStatus.COMPLETED,
                          PaymentStatus.REFUNDED,
                          "rollback test");
                      throw new IllegalStateException("force rollback");
                    }))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("force rollback");
    assertThat(payments.findById(paymentId).orElseThrow().getStatus())
        .isEqualTo(PaymentStatus.COMPLETED);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_event_outbox", Long.class))
        .isEqualTo(outboxCount);
  }

  private Map<String, Object> completedEvent(UUID paymentId) {
    return jdbc.queryForMap(
        "SELECT id, published_at, attempt_count FROM payment_event_outbox "
            + "WHERE payload::jsonb ->> 'paymentId' = ? "
            + "AND payload::jsonb ->> 'status' = 'COMPLETED' "
            + "ORDER BY created_at DESC LIMIT 1",
        paymentId.toString());
  }

  private int receiptCount(UUID eventId, String consumer) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM payment_event_receipts WHERE event_id = ? AND consumer_name = ?",
        Integer.class,
        eventId,
        consumer);
  }

  private ResponseEntity<PaymentResponse> pay(String token, String idempotencyKey) {
    return rest.exchange(
        "/api/payments",
        HttpMethod.POST,
        new HttpEntity<>(
            new CreatePaymentRequest(
                ELECTRO_SERVICE,
                new BigDecimal("250.50"),
                Map.of("meterNumber", "EL-1001")),
            bearer(token, idempotencyKey)),
        PaymentResponse.class);
  }

  private List<Map<String, Object>> notificationsFor(UUID paymentId) {
    return jdbc.queryForList(
        "SELECT channel, status, retry_count, content "
            + "FROM notifications WHERE payment_id = ? ORDER BY channel",
        paymentId);
  }

  private String registerAndTopUp() {
    String phone =
        "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
    String password = "Strong-password-123";
    rest.postForEntity(
        "/auth/register",
        new RegisterRequest("Notification Customer", phone, phone + "@test.eg", password),
        Void.class);
    ResponseEntity<LoginResponse> login =
        rest.postForEntity(
            "/auth/login", new LoginRequest(phone, password), LoginResponse.class);
    String token = login.getBody().token();
    rest.exchange(
        "/wallet/topup",
        HttpMethod.POST,
        new HttpEntity<>(new TopUpRequest(new BigDecimal("1000.00"), "card"), bearer(token, null)),
        TopUpResponse.class);
    return token;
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
}
