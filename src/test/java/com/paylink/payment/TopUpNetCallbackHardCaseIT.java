package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.AgentRegisterRequest;
import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.biller.topupnet.dto.TopUpNetCallbackRequest;
import com.paylink.biller.topupnet.dto.TopUpNetCallbackResponse;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * End-to-end integration tests for TopUpNet async top-ups, Hard Case #6 (duplicate callbacks),
 * timeout -> UNKNOWN -> callback completion, FAILED -> REFUNDED, and 40% agent commission (FR-14,
 * FR-16, FR-17).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"paylink.billers.topupnet.timeout-ms=150"})
@Testcontainers
class TopUpNetCallbackHardCaseIT {

  private static final UUID TOPUP_SERVICE =
      UUID.fromString("20000000-0000-0000-0000-000000000003");

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  private static HttpServer topUpNetServer;

  @Autowired private TestRestTemplate rest;
  @Autowired private JdbcTemplate jdbc;

  @BeforeAll
  static void startMockTopUpNetServer() throws IOException {
    topUpNetServer = HttpServer.create(new InetSocketAddress(0), 0);
    topUpNetServer.createContext(
        "/api/topupnet/inquiry",
        exchange -> {
          byte[] body =
              """
              {"phoneNumber":"01012345678","carrier":"TopUpNet","eligible":true,"status":"ELIGIBLE","message":"Eligible"}
              """
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
          }
        });
    topUpNetServer.createContext(
        "/api/topupnet/topup",
        exchange -> {
          String requestBody =
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          if (requestBody.contains("01000009999")) {
            try {
              Thread.sleep(300);
            } catch (InterruptedException ignored) {
              Thread.currentThread().interrupt();
            }
          }
          byte[] body =
              """
              {"transactionId":"TUN-MOCK-1","referenceId":"REF","status":"ACCEPTED","message":"Accepted"}
              """
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(202, body.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
          }
        });
    topUpNetServer.start();
  }

  @AfterAll
  static void stopMockTopUpNetServer() {
    if (topUpNetServer != null) {
      topUpNetServer.stop(0);
    }
  }

  @DynamicPropertySource
  static void registerTopUpNetUrl(DynamicPropertyRegistry registry) {
    registry.add(
        "paylink.billers.topupnet.base-url",
        () -> "http://localhost:" + topUpNetServer.getAddress().getPort());
  }

  @Test
  void hardCase6DuplicateSuccessCallbackCompletesPaymentAndChargesOnce() {
    String token = registerCustomerAndTopUp("500.00");

    // Verify 1.5% fee with 1.00 EGP minimum
    ResponseEntity<BillInquiryResponse> smallInquiry =
        rest.exchange(
            "/api/payments/inquire",
            HttpMethod.POST,
            new HttpEntity<>(
                new BillInquiryRequest(
                    TOPUP_SERVICE, new BigDecimal("20.00"), Map.of("phone_number", "01012345678")),
                bearer(token)),
            BillInquiryResponse.class);
    assertThat(smallInquiry.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(smallInquiry.getBody().fee()).isEqualByComparingTo("1.00");
    assertThat(smallInquiry.getBody().total()).isEqualByComparingTo("21.00");

    // Submit 100.00 EGP top-up (fee 1.50, total 101.50) -> ACCEPTED -> SENT_TO_BILLER
    ResponseEntity<PaymentResponse> initiated =
        rest.exchange(
            "/api/payments",
            HttpMethod.POST,
            new HttpEntity<>(
                new CreatePaymentRequest(
                    TOPUP_SERVICE, new BigDecimal("100.00"), Map.of("phone_number", "01012345678")),
                bearer(token)),
            PaymentResponse.class);
    assertThat(initiated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    PaymentResponse payment = initiated.getBody();
    assertThat(payment).isNotNull();
    assertThat(payment.state()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
    assertThat(payment.fee()).isEqualByComparingTo("1.50");
    assertThat(payment.total()).isEqualByComparingTo("101.50");

    // Hold is active: available 398.50, held 101.50
    BalanceResponse pendingBalance = balanceOf(token);
    assertThat(pendingBalance.available()).isEqualByComparingTo("398.50");
    assertThat(pendingBalance.held()).isEqualByComparingTo("101.50");

    // First SUCCESS callback (unauthenticated webhook) -> PROCESSED / COMPLETED
    TopUpNetCallbackRequest callback =
        new TopUpNetCallbackRequest(
            payment.referenceCode(), "TUN-TX-1", "SUCCESS", "Top-up completed");
    ResponseEntity<TopUpNetCallbackResponse> firstCallback =
        rest.postForEntity("/api/callbacks/topupnet", callback, TopUpNetCallbackResponse.class);
    assertThat(firstCallback.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(firstCallback.getBody().result()).isEqualTo("PROCESSED");
    assertThat(firstCallback.getBody().paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);

    // Duplicate SUCCESS callback -> HTTP 200 DUPLICATE_IGNORED
    ResponseEntity<TopUpNetCallbackResponse> duplicateCallback =
        rest.postForEntity("/api/callbacks/topupnet", callback, TopUpNetCallbackResponse.class);
    assertThat(duplicateCallback.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(duplicateCallback.getBody().result()).isEqualTo("DUPLICATE_IGNORED");
    assertThat(duplicateCallback.getBody().paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);

    // Balance and ledger were finalized only once
    BalanceResponse finalBalance = balanceOf(token);
    assertThat(finalBalance.available()).isEqualByComparingTo("398.50");
    assertThat(finalBalance.held()).isEqualByComparingTo("0.00");

    List<String> transitions =
        jdbc.queryForList(
            "SELECT to_state FROM payment_status_transitions WHERE payment_id = ? ORDER BY changed_at ASC",
            String.class,
            payment.paymentId());
    assertThat(transitions)
        .containsExactly("INITIATED", "FUNDS_HELD", "SENT_TO_BILLER", "COMPLETED");

    List<String> ledgerTypes =
        jdbc.queryForList(
            "SELECT entry_type FROM ledger_entries WHERE payment_id = ? ORDER BY created_at ASC",
            String.class,
            payment.paymentId());
    assertThat(ledgerTypes)
        .containsExactly("HOLD_PLACED", "HOLD_PLACED", "HOLD_CONVERTED", "FEE_INCOME");
  }

  @Test
  void concurrentDuplicateCallbacksProcessExactlyOnce() throws Exception {
    String token = registerCustomerAndTopUp("300.00");
    PaymentResponse payment =
        rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                    new CreatePaymentRequest(
                        TOPUP_SERVICE,
                        new BigDecimal("100.00"),
                        Map.of("phone_number", "01000006666")),
                    bearer(token)),
                PaymentResponse.class)
            .getBody();
    assertThat(payment).isNotNull();

    TopUpNetCallbackRequest callback =
        new TopUpNetCallbackRequest(
            payment.referenceCode(), "TUN-CONC-1", "SUCCESS", "Top-up completed");

    int threads = 4;
    CountDownLatch startGate = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    List<Future<ResponseEntity<TopUpNetCallbackResponse>>> futures = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      futures.add(
          pool.submit(
              () -> {
                startGate.await();
                return rest.postForEntity(
                    "/api/callbacks/topupnet", callback, TopUpNetCallbackResponse.class);
              }));
    }
    startGate.countDown();

    int processedCount = 0;
    int duplicateCount = 0;
    for (Future<ResponseEntity<TopUpNetCallbackResponse>> future : futures) {
      ResponseEntity<TopUpNetCallbackResponse> resp = future.get();
      assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
      if ("PROCESSED".equals(resp.getBody().result())) {
        processedCount++;
      } else if ("DUPLICATE_IGNORED".equals(resp.getBody().result())) {
        duplicateCount++;
      }
    }
    pool.shutdownNow();

    assertThat(processedCount).isEqualTo(1);
    assertThat(duplicateCount).isEqualTo(threads - 1);

    Integer convertCount =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM ledger_entries WHERE payment_id = ? AND entry_type = 'HOLD_CONVERTED'",
            Integer.class,
            payment.paymentId());
    Integer feeCount =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM ledger_entries WHERE payment_id = ? AND entry_type = 'FEE_INCOME'",
            Integer.class,
            payment.paymentId());
    assertThat(convertCount).isEqualTo(1);
    assertThat(feeCount).isEqualTo(1);
  }

  @Test
  void failedCallbackTransitionsToFailedThenRefundedAndReleasesHold() {
    String token = registerCustomerAndTopUp("200.00");
    PaymentResponse payment =
        rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                    new CreatePaymentRequest(
                        TOPUP_SERVICE,
                        new BigDecimal("100.00"),
                        Map.of("phone_number", "01000000000")),
                    bearer(token)),
                PaymentResponse.class)
            .getBody();
    assertThat(payment).isNotNull();
    assertThat(payment.state()).isEqualTo(PaymentStatus.SENT_TO_BILLER);

    TopUpNetCallbackRequest failedCallback =
        new TopUpNetCallbackRequest(
            payment.referenceCode(), "TUN-FAIL-1", "FAILED", "Carrier rejected top-up");
    ResponseEntity<TopUpNetCallbackResponse> first =
        rest.postForEntity(
            "/api/callbacks/topupnet", failedCallback, TopUpNetCallbackResponse.class);
    assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(first.getBody().result()).isEqualTo("PROCESSED");
    assertThat(first.getBody().paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);

    ResponseEntity<TopUpNetCallbackResponse> duplicate =
        rest.postForEntity(
            "/api/callbacks/topupnet", failedCallback, TopUpNetCallbackResponse.class);
    assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(duplicate.getBody().result()).isEqualTo("DUPLICATE_IGNORED");
    assertThat(duplicate.getBody().paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);

    BalanceResponse balance = balanceOf(token);
    assertThat(balance.available()).isEqualByComparingTo("200.00");
    assertThat(balance.held()).isEqualByComparingTo("0.00");

    List<String> transitions =
        jdbc.queryForList(
            "SELECT to_state FROM payment_status_transitions WHERE payment_id = ? ORDER BY changed_at ASC",
            String.class,
            payment.paymentId());
    assertThat(transitions)
        .containsExactly("INITIATED", "FUNDS_HELD", "SENT_TO_BILLER", "FAILED", "REFUNDED");
    assertThat(jdbc.queryForObject(
            "SELECT status FROM holds WHERE payment_id = ?",
            String.class,
            payment.paymentId())).isEqualTo("RELEASED");
    assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM ledger_entries WHERE payment_id = ? AND entry_type = 'HOLD_RELEASED'",
            Integer.class,
            payment.paymentId())).isEqualTo(2);
    assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_log WHERE action = 'PAYMENT_REFUNDED' AND entity_id = ?",
            Integer.class,
            payment.referenceCode())).isEqualTo(1);
  }

  @Test
  void timeoutMarksUnknownThenLateCallbackCompletesAndCreditsAgentCommission() {
    String agentToken = registerAgentAndTopUp("500.00");

    // 01000009999 sleeps > timeout -> UNKNOWN, hold stays active, no commission yet
    ResponseEntity<PaymentResponse> timedOutPayment =
        rest.exchange(
            "/api/payments",
            HttpMethod.POST,
            new HttpEntity<>(
                new CreatePaymentRequest(
                    TOPUP_SERVICE, new BigDecimal("100.00"), Map.of("phone_number", "01000009999")),
                bearer(agentToken)),
            PaymentResponse.class);
    assertThat(timedOutPayment.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    PaymentResponse payment = timedOutPayment.getBody();
    assertThat(payment).isNotNull();
    assertThat(payment.state()).isEqualTo(PaymentStatus.UNKNOWN);

    BalanceResponse whileUnknown = balanceOf(agentToken);
    assertThat(whileUnknown.available()).isEqualByComparingTo("398.50");
    assertThat(whileUnknown.held()).isEqualByComparingTo("101.50");

    Integer commissionBeforeCompletion =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM ledger_entries WHERE payment_id = ? AND entry_type = 'COMMISSION'",
            Integer.class,
            payment.paymentId());
    assertThat(commissionBeforeCompletion).isEqualTo(0);

    // Late SUCCESS callback transitions UNKNOWN -> COMPLETED and credits 40% of 1.50 = 0.60 EGP
    ResponseEntity<TopUpNetCallbackResponse> lateSuccess =
        rest.postForEntity(
            "/api/callbacks/topupnet",
            new TopUpNetCallbackRequest(
                payment.referenceCode(), "TUN-LATE-1", "SUCCESS", "Completed late"),
            TopUpNetCallbackResponse.class);
    assertThat(lateSuccess.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(lateSuccess.getBody().result()).isEqualTo("PROCESSED");
    assertThat(lateSuccess.getBody().paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);

    BalanceResponse afterCompletion = balanceOf(agentToken);
    // 500.00 - 101.50 + 0.60 commission = 399.10
    assertThat(afterCompletion.available()).isEqualByComparingTo("399.10");
    assertThat(afterCompletion.held()).isEqualByComparingTo("0.00");

    List<String> transitions =
        jdbc.queryForList(
            "SELECT to_state FROM payment_status_transitions WHERE payment_id = ? ORDER BY changed_at ASC",
            String.class,
            payment.paymentId());
    assertThat(transitions)
        .containsExactly("INITIATED", "FUNDS_HELD", "SENT_TO_BILLER", "UNKNOWN", "COMPLETED");

    BigDecimal commissionAmount =
        jdbc.queryForObject(
            "SELECT amount FROM ledger_entries WHERE payment_id = ? AND entry_type = 'COMMISSION'",
            BigDecimal.class,
            payment.paymentId());
    assertThat(commissionAmount).isEqualByComparingTo("0.60");
  }

  @Test
  void agentFailedCallbackCreditsNoCommissionAndReleasesHold() {
    String agentToken = registerAgentAndTopUp("200.00");

    PaymentResponse payment =
        rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                    new CreatePaymentRequest(
                        TOPUP_SERVICE,
                        new BigDecimal("100.00"),
                        Map.of("phone_number", "01000000000")),
                    bearer(agentToken)),
                PaymentResponse.class)
            .getBody();
    assertThat(payment).isNotNull();
    assertThat(payment.state()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
    assertThat(countCommission(payment.paymentId())).isZero();

    ResponseEntity<TopUpNetCallbackResponse> failedCallback =
        rest.postForEntity(
            "/api/callbacks/topupnet",
            new TopUpNetCallbackRequest(
                payment.referenceCode(), "TUN-AGENT-FAIL", "FAILED", "Carrier rejected top-up"),
            TopUpNetCallbackResponse.class);
    assertThat(failedCallback.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(failedCallback.getBody().result()).isEqualTo("PROCESSED");
    assertThat(failedCallback.getBody().paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);

    assertThat(countCommission(payment.paymentId())).isZero();
    Integer commissionAudits =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_log WHERE action = 'COMMISSION_CREDITED' AND entity_id = ?",
            Integer.class,
            payment.referenceCode());
    assertThat(commissionAudits).isZero();

    BalanceResponse balance = balanceOf(agentToken);
    assertThat(balance.available()).isEqualByComparingTo("200.00");
    assertThat(balance.held()).isEqualByComparingTo("0.00");
  }

  @Test
  void duplicateSuccessCallbackForAgentCreditsCommissionOnce() {
    String agentToken = registerAgentAndTopUp("500.00");

    PaymentResponse payment =
        rest.exchange(
                "/api/payments",
                HttpMethod.POST,
                new HttpEntity<>(
                    new CreatePaymentRequest(
                        TOPUP_SERVICE,
                        new BigDecimal("100.00"),
                        Map.of("phone_number", "01012345678")),
                    bearer(agentToken)),
                PaymentResponse.class)
            .getBody();
    assertThat(payment).isNotNull();
    assertThat(payment.state()).isEqualTo(PaymentStatus.SENT_TO_BILLER);
    assertThat(countCommission(payment.paymentId())).isZero();

    TopUpNetCallbackRequest callback =
        new TopUpNetCallbackRequest(
            payment.referenceCode(), "TUN-AGENT-OK", "SUCCESS", "Top-up completed");
    ResponseEntity<TopUpNetCallbackResponse> first =
        rest.postForEntity("/api/callbacks/topupnet", callback, TopUpNetCallbackResponse.class);
    assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(first.getBody().paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);

    ResponseEntity<TopUpNetCallbackResponse> duplicate =
        rest.postForEntity("/api/callbacks/topupnet", callback, TopUpNetCallbackResponse.class);
    assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(duplicate.getBody().result()).isEqualTo("DUPLICATE_IGNORED");
    assertThat(duplicate.getBody().paymentStatus()).isEqualTo(PaymentStatus.COMPLETED);

    assertThat(countCommission(payment.paymentId())).isEqualTo(1);
    BigDecimal commissionAmount =
        jdbc.queryForObject(
            "SELECT amount FROM ledger_entries WHERE payment_id = ? AND entry_type = 'COMMISSION'",
            BigDecimal.class,
            payment.paymentId());
    assertThat(commissionAmount).isEqualByComparingTo("0.60");
    Integer commissionAudits =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_log WHERE action = 'COMMISSION_CREDITED' AND entity_id = ?",
            Integer.class,
            payment.referenceCode());
    assertThat(commissionAudits).isEqualTo(1);

    BalanceResponse balance = balanceOf(agentToken);
    assertThat(balance.available()).isEqualByComparingTo("399.10");
    assertThat(balance.held()).isEqualByComparingTo("0.00");
  }

  private Integer countCommission(UUID paymentId) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM ledger_entries WHERE payment_id = ? AND entry_type = 'COMMISSION'",
        Integer.class,
        paymentId);
  }

  private String registerCustomerAndTopUp(String amount) {
    String phone = uniquePhone();
    String password = "Strong-password-123";
    ResponseEntity<Void> reg =
        rest.postForEntity(
            "/auth/register",
            new RegisterRequest("TopUp Customer", phone, phone + "@test.eg", password),
            Void.class);
    assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return loginAndTopUp(phone, password, amount);
  }

  private String registerAgentAndTopUp(String amount) {
    String phone = uniquePhone();
    String password = "Strong-password-123";
    String agentCode = "AG-" + UUID.randomUUID().toString().substring(0, 8);
    ResponseEntity<Void> reg =
        rest.postForEntity(
            "/auth/register/agent",
            new AgentRegisterRequest("TopUp Agent", phone, phone + "@test.eg", password, agentCode),
            Void.class);
    assertThat(reg.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return loginAndTopUp(phone, password, amount);
  }

  private String loginAndTopUp(String phone, String password, String amount) {
    ResponseEntity<LoginResponse> login =
        rest.postForEntity("/auth/login", new LoginRequest(phone, password), LoginResponse.class);
    assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
    String token = login.getBody().token();
    ResponseEntity<TopUpResponse> topUp =
        rest.exchange(
            "/wallet/topup",
            HttpMethod.POST,
            new HttpEntity<>(new TopUpRequest(new BigDecimal(amount), "card"), bearer(token)),
            TopUpResponse.class);
    assertThat(topUp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return token;
  }

  private BalanceResponse balanceOf(String token) {
    ResponseEntity<BalanceResponse> response =
        rest.exchange(
            "/wallet/balance", HttpMethod.GET, new HttpEntity<>(bearer(token)), BalanceResponse.class);
    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    return response.getBody();
  }

  private static String uniquePhone() {
    return "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
  }

  private static HttpHeaders bearer(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    headers.setContentType(MediaType.APPLICATION_JSON);
    return headers;
  }
}
