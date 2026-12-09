package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.catalog.BillerService;
import com.paylink.catalog.BillerServiceRepository;
import com.paylink.wallet.BalanceResponse;
import com.paylink.wallet.TopUpRequest;
import com.paylink.wallet.TopUpResponse;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integration test for V11 retry columns, {@link RetryScheduler}, and {@link RetryCommand} against
 * PostgreSQL and ElectroCo status queries (FR-13).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"paylink.retry.poll-delay-ms=600000"})
@Testcontainers
class RetrySchedulerIT {

  private static final UUID ELECTRO_SERVICE =
      UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID ELECTRO_BILLER =
      UUID.fromString("10000000-0000-0000-0000-000000000001");

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  private static HttpServer electroCoServer;
  private static final Map<String, String> statusResponses = new ConcurrentHashMap<>();

  @Autowired private TestRestTemplate rest;
  @Autowired private RetryScheduler retryScheduler;
  @Autowired private PaymentRepository payments;
  @Autowired private PaymentStatusTransitionRepository transitions;
  @Autowired private BillerRepository billers;
  @Autowired private BillerServiceRepository services;
  @Autowired private WalletService walletService;
  @Autowired private TransactionTemplate txTemplate;
  @Autowired private JdbcTemplate jdbc;

  @BeforeAll
  static void startMockElectroCo() throws IOException {
    electroCoServer = HttpServer.create(new InetSocketAddress(0), 0);
    electroCoServer.createContext(
        "/api/electroco/payments/",
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          String ref = path.substring(path.lastIndexOf('/') + 1);
          String mode = statusResponses.getOrDefault(ref, "UNAVAILABLE");
          if ("CONFIRMED".equals(mode)) {
            byte[] body =
                ("{\"transactionId\":\"EC-RETRY-1\",\"referenceId\":\""
                        + ref
                        + "\",\"status\":\"CONFIRMED\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
              out.write(body);
            }
          } else if ("REFUSED".equals(mode)) {
            byte[] body =
                "{\"error\":\"BILLER_REFUSED\",\"message\":\"Payment refused\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(422, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
              out.write(body);
            }
          } else {
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
              out.write(body);
            }
          }
        });
    electroCoServer.start();
  }

  @AfterAll
  static void stopMockElectroCo() {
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
  void retryCommandResolvesUnknownToCompletedAndConvertsHold() {
    UserSetup user = registerAndTopUp("300.00");
    Payment unknown = createUnknownPaymentWithHold(user.userId(), "PAY-IT-CONF-1");
    statusResponses.put("PAY-IT-CONF-1", "CONFIRMED");

    retryScheduler.schedulePayment(unknown.getId());
    makeDueNow(unknown.getId());
    retryScheduler.processDueRetries();

    Payment reloaded = payments.findById(unknown.getId()).orElseThrow();
    assertThat(reloaded.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(reloaded.getNextRetryAt()).isNull();

    BalanceResponse balance = balanceOf(user.token());
    assertThat(balance.available()).isEqualByComparingTo("197.50");
    assertThat(balance.held()).isEqualByComparingTo("0.00");
    assertThat(transitions.findByPaymentIdOrderByChangedAtAsc(unknown.getId()))
        .extracting(PaymentStatusTransition::getToState)
        .contains(PaymentStatus.COMPLETED);
  }

  @Test
  void stopsAfterThreeNoAnswerAttemptsAndLeavesPaymentUnknown() {
    UserSetup user = registerAndTopUp("300.00");
    Payment unknown = createUnknownPaymentWithHold(user.userId(), "PAY-IT-UNAVAIL-1");
    statusResponses.put("PAY-IT-UNAVAIL-1", "UNAVAILABLE");

    retryScheduler.schedulePayment(unknown.getId());
    for (int i = 1; i <= 3; i++) {
      makeDueNow(unknown.getId());
      retryScheduler.processDueRetries();
    }

    Payment reloaded = payments.findById(unknown.getId()).orElseThrow();
    assertThat(reloaded.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
    assertThat(reloaded.getRetryAttempt()).isEqualTo(3);
    assertThat(reloaded.getNextRetryAt()).isNull();

    // Hold stays intact while UNKNOWN (never refunded automatically)
    BalanceResponse balance = balanceOf(user.token());
    assertThat(balance.available()).isEqualByComparingTo("197.50");
    assertThat(balance.held()).isEqualByComparingTo("102.50");
  }

  private Payment createUnknownPaymentWithHold(UUID userId, String refCode) {
    return txTemplate.execute(
        status -> {
          Wallet wallet = walletService.walletOfUser(userId);
          Biller biller = billers.findById(ELECTRO_BILLER).orElseThrow();
          BillerService service = services.findById(ELECTRO_SERVICE).orElseThrow();

          Payment p = new Payment(PaymentStatus.UNKNOWN);
          p.setReferenceCode(refCode);
          p.setCustomer(wallet.getUser());
          p.setWallet(wallet);
          p.setBiller(biller);
          p.setService(service);
          p.setAmount(new BigDecimal("100.00"));
          p.setFeeAmount(new BigDecimal("2.50"));
          p.setTotalAmount(new BigDecimal("102.50"));
          p.setIdempotencyKey("idem-" + refCode);
          p = payments.saveAndFlush(p);

          walletService.holdFunds(
              wallet.getId(), p.getId(), com.paylink.shared.money.Money.egp("102.50"));
          return p;
        });
  }

  private void makeDueNow(UUID paymentId) {
    jdbc.update(
        "UPDATE payments SET next_retry_at = ? WHERE id = ?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(5)),
        paymentId);
  }

  private UserSetup registerAndTopUp(String amount) {
    String phone =
        "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
    String password = "Strong-password-123";
    ResponseEntity<Void> reg =
        rest.postForEntity(
            "/auth/register",
            new RegisterRequest("Retry User", phone, phone + "@test.eg", password),
            Void.class);
    assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);

    ResponseEntity<LoginResponse> login =
        rest.postForEntity("/auth/login", new LoginRequest(phone, password), LoginResponse.class);
    String token = login.getBody().token();

    ResponseEntity<TopUpResponse> topUp =
        rest.exchange(
            "/wallet/topup",
            HttpMethod.POST,
            new HttpEntity<>(new TopUpRequest(new BigDecimal(amount), "card"), bearer(token)),
            TopUpResponse.class);
    assertThat(topUp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return new UserSetup(login.getBody().userId(), token);
  }

  private BalanceResponse balanceOf(String token) {
    return rest.exchange(
            "/wallet/balance", HttpMethod.GET, new HttpEntity<>(bearer(token)), BalanceResponse.class)
        .getBody();
  }

  private static HttpHeaders bearer(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    headers.setContentType(MediaType.APPLICATION_JSON);
    return headers;
  }

  private record UserSetup(UUID userId, String token) {}
}
