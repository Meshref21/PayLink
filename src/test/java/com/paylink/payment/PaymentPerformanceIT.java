package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.wallet.TopUpRequest;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * QA2 performance evidence (brief: 100 payments per second sustained for 60 seconds
 * against the mock billers). Runs the FULL HTTP stack - fraud, fee, hold, ledger,
 * outbox - against Testcontainers PostgreSQL and an in-test biller stub, with
 * MULTIPLE wallets in parallel (like the brief's "multiple customers" scenario).
 *
 * <p>Disabled by default so normal builds stay fast. Run it with:</p>
 * <pre>mvn verify -Dtest=PaymentPerformanceIT -Dpaylink.perf=true</pre>
 *
 * <p>Fraud/limit config is lifted through the database before the run (the same
 * keys the admin console edits, FR-24) so the load is not rejected by the
 * velocity rule or the daily limit.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@EnabledIfSystemProperty(named = "paylink.perf", matches = "true")
class PaymentPerformanceIT {

  private static final int THREADS = 12;
  private static final int CUSTOMERS = 10;
  private static final int TARGET_PAYMENTS = 6_000; // 100/s x 60 s
  private static final String SERVICE_ID = "20000000-0000-0000-0000-000000000001";

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  private static HttpServer biller;

  @Autowired private TestRestTemplate rest;
  @Autowired private JdbcTemplate jdbc;

  @BeforeAll
  static void startBillerStub() throws IOException {
    biller = HttpServer.create(new InetSocketAddress(0), 0);
    // Any meter is UNPAID for 100.00 EGP - every load payment gets a fresh bill.
    biller.createContext("/api/electroco/bills/", exchange -> {
      byte[] body = """
          {"meterNumber":"x","customerName":"Load","amountDue":100.00,"currency":"EGP","status":"UNPAID"}
          """.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    // Every payment is confirmed immediately.
    biller.createContext("/api/electroco/payments", exchange -> {
      byte[] body = """
          {"transactionId":"TX","referenceId":"REF","status":"CONFIRMED"}
          """.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    });
    biller.start();
  }

  @AfterAll
  static void stopBillerStub() {
    if (biller != null) {
      biller.stop(0);
    }
  }

  @DynamicPropertySource
  static void billerUrl(DynamicPropertyRegistry registry) {
    registry.add("paylink.billers.electroco.base-url",
        () -> "http://localhost:" + biller.getAddress().getPort());
  }

  @BeforeEach
  void raiseLimitsForLoad() {
    // The fraud chain reads these on every payment (FR-18/19): lift them so the
    // load is not rejected - the same keys the admin console edits (FR-24).
    jdbc.update("UPDATE configuration_settings SET setting_value = '100000000' "
        + "WHERE setting_key = 'limit.daily.verified'");
    jdbc.update("UPDATE configuration_settings SET setting_value = '100000000' "
        + "WHERE setting_key = 'velocity.max_payments'");
  }

  @Test
  void sustainsAtLeast100PaymentsPerSecond() throws Exception {
    List<String> tokens = new ArrayList<>();
    for (int c = 0; c < CUSTOMERS; c++) {
      tokens.add(registerLoginTopUpAndVerify(c, "200000.00"));
    }

    HttpHeaders[] auth = tokens.stream().map(token -> {
      HttpHeaders headers = new HttpHeaders();
      headers.setBearerAuth(token);
      headers.setContentType(MediaType.APPLICATION_JSON);
      return headers;
    }).toArray(HttpHeaders[]::new);

    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(THREADS);
    AtomicInteger ok = new AtomicInteger();
    AtomicInteger failed = new AtomicInteger();
    AtomicInteger submitted = new AtomicInteger();
    AtomicReference<String> firstFailure = new AtomicReference<>();
    ExecutorService pool = Executors.newFixedThreadPool(THREADS);

    for (int thread = 0; thread < THREADS; thread++) {
      final int id = thread;
      final HttpHeaders threadAuth = auth[thread % CUSTOMERS];
      pool.submit(() -> {
        try {
          start.await();
          while (submitted.get() < TARGET_PAYMENTS) {
            long seq = issued.incrementAndGet();
            submitted.incrementAndGet();
            HttpHeaders headers = new HttpHeaders();
            headers.putAll(threadAuth);
            headers.set("Idempotency-Key", "perf-" + id + "-" + seq);
            CreatePaymentRequest paymentRequest = new CreatePaymentRequest(
                UUID.fromString(SERVICE_ID), new BigDecimal("100.00"),
                Map.of("meterNumber", String.format("%011d", seq)));
            HttpEntity<CreatePaymentRequest> entity =
                new HttpEntity<>(paymentRequest, headers);
            try {
              var response = rest.exchange("/api/payments", HttpMethod.POST,
                  entity, PaymentResponse.class);
              if (response.getStatusCode() == HttpStatus.CREATED
                  && response.getBody() != null
                  && response.getBody().state() == PaymentStatus.COMPLETED) {
                ok.incrementAndGet();
              } else {
                failed.incrementAndGet();
                firstFailure.compareAndSet(null,
                    "HTTP " + response.getStatusCode() + " " + response.getBody());
              }
            } catch (Exception e) {
              failed.incrementAndGet();
              firstFailure.compareAndSet(null, e.toString());
            }
          }
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        } finally {
          done.countDown();
        }
      });
    }

    long started = System.nanoTime();
    start.countDown();
    boolean finished = done.await(90, TimeUnit.SECONDS);
    long elapsed = System.nanoTime() - started;
    pool.shutdownNow();
    assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

    int payments = ok.get();
    double seconds = elapsed / 1_000_000_000.0;
    double perSecond = payments / Math.max(seconds, 0.001);
    System.out.printf(
        "QA2 result: %d/%d payments COMPLETED, %d failed, %.1f s elapsed, %d threads "
        + "over %d wallets -> %.0f payments/s%n",
        payments, submitted.get(), failed.get(), seconds, THREADS, CUSTOMERS, perSecond);
    System.out.println("QA2 first failure: " + firstFailure.get());

    assertThat(finished).as("run finished inside the 90 s window").isTrue();
    assertThat(payments).as("all submitted payments completed").isEqualTo(TARGET_PAYMENTS);
    assertThat(perSecond)
        .as("sustained payments per second (QA2: >= 100/s)")
        .isGreaterThanOrEqualTo(100);
  }

  private static final AtomicLong issued = new AtomicLong();

  private String registerLoginTopUpAndVerify(int index, String amount) {
    String phone = String.format("010%08d", 900_000_000 + index);
    rest.exchange("/auth/register", HttpMethod.POST,
        new HttpEntity<>(new RegisterRequest("Load Customer " + index, phone,
            phone + "@mail.com", "secret123"), jsonHeaders()), String.class);
    var login = rest.exchange("/auth/login", HttpMethod.POST,
        new HttpEntity<>(new com.paylink.account.LoginRequest(phone, "secret123"),
            jsonHeaders()), LoginResponse.class);
    String token = login.getBody().token();
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    headers.setContentType(MediaType.APPLICATION_JSON);
    rest.exchange("/wallet/topup", HttpMethod.POST,
        new HttpEntity<>(new TopUpRequest(new BigDecimal(amount), "simulated card"),
            headers), String.class);
    // Verified level lifts the daily limit (FR-2) - the fraud rule reads the
    // level from the database per payment.
    jdbc.update("UPDATE users SET verification_level = 'VERIFIED' WHERE phone_number = ?",
        phone);
    return token;
  }

  private static HttpHeaders jsonHeaders() {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    return headers;
  }
}
