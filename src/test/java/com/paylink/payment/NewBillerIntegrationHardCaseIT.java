package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Hard Case #8 integration test (QA5 modifiability, brief section 2.7):
 * a brand-new biller is added by writing ONE new adapter (the integration) and
 * inserting its catalog rows (the configuration) — and a full payment flows
 * end-to-end with zero changes to the orchestrator, wallet, fees, fraud or
 * any other module.
 *
 * <p>The "new integration" is simulated by the {@link TestCoConfig} adapter bean
 * registered under the {@code TESTCO} biller code, exactly like a real integration
 * class would be; the catalog rows are inserted below, exactly like a real admin
 * action or seed migration would.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class NewBillerIntegrationHardCaseIT {

  private static final UUID TESTCO_BILLER_ID =
      UUID.fromString("31000000-0000-0000-0000-000000000001");
  private static final UUID TESTCO_SERVICE_ID =
      UUID.fromString("31000000-0000-0000-0000-000000000002");

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  /** Counts the payments that reached the NEW integration. */
  static final AtomicInteger TESTCO_PAY_CALLS = new AtomicInteger();

  @Autowired private TestRestTemplate rest;
  @Autowired private JdbcTemplate jdbc;

  /**
   * The only production-code-shaped thing this hard case adds: the new biller's
   * adapter, registered under its code like every other integration.
   */
  @TestConfiguration
  static class TestCoConfig {
    @Bean("TESTCO")
    BillerAdapter testCoAdapter() {
      return new BillerAdapter() {
        @Override
        public BillerResponse inquire(BillerRequest request) {
          return new BillerResponse(
              request.reference(), null, "UNPAID", "Due 40.00 EGP", false, Money.egp("40.00"));
        }

        @Override
        public BillerResponse pay(BillerRequest request) {
          TESTCO_PAY_CALLS.incrementAndGet();
          return new BillerResponse(
              request.reference(), "TC-" + request.reference(), "CONFIRMED", "paid", false);
        }

        @Override
        public BillerResponse queryStatus(String reference) {
          return new BillerResponse(reference, "TC-" + reference, "CONFIRMED", "paid", false);
        }
      };
    }
  }

  @Test
  void hardCase8NewBillerWorksWithOnlyIntegrationAndConfiguration() {
    // 1. The "configuration": catalog rows for the new biller (what an admin adds).
    jdbc.update(
        "INSERT INTO billers (id, name, code, active) VALUES (?, 'TestCo', 'TESTCO', TRUE)",
        TESTCO_BILLER_ID);
    jdbc.update(
        "INSERT INTO biller_services (id, biller_id, type, min_amount, max_amount, active)"
            + " VALUES (?, ?, 'TEST', 5.00, 10000.00, TRUE)",
        TESTCO_SERVICE_ID, TESTCO_BILLER_ID);
    jdbc.update(
        "INSERT INTO input_fields (service_id, name, type, required, validation_pattern)"
            + " VALUES (?, 'testId', 'TEXT', TRUE, '^[0-9]{3,10}$')",
        TESTCO_SERVICE_ID);
    jdbc.update(
        "INSERT INTO fee_rules (service_id, rule_type) VALUES (?, 'FIXED')",
        TESTCO_SERVICE_ID);

    // 2. A customer with a funded wallet (existing modules, unchanged).
    String token = registerAndTopUp("100.00");

    // 3. A full payment flows to the NEW biller through the untouched orchestrator.
    var response = rest.exchange(
        "/api/payments",
        HttpMethod.POST,
        new HttpEntity<>(
            new CreatePaymentRequest(
                TESTCO_SERVICE_ID, new BigDecimal("40.00"), Map.of("testId", "123")),
            bearerWithKey(token, "idem-testco-" + UUID.randomUUID())),
        PaymentResponse.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().state()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(response.getBody().billerCode()).isEqualTo("TESTCO");
    assertThat(TESTCO_PAY_CALLS.get()).isEqualTo(1);

    // 4. The wallet was charged exactly amount + fixed fee (2.50 EGP from config):
    //    100.00 - 42.50 = 57.50.
    var balance = rest.exchange(
        "/wallet/balance", HttpMethod.GET, new HttpEntity<>(bearer(token)), BalanceResponse.class);
    assertThat(balance.getBody().available()).isEqualByComparingTo("57.50");

    // 5. The payment is fully auditable through the existing support path (FR-20).
    Integer historyCount = jdbc.queryForObject(
        "SELECT COUNT(*) FROM payment_status_transitions t"
            + " JOIN payments p ON p.id = t.payment_id WHERE p.biller_id = ?",
        Integer.class, TESTCO_BILLER_ID);
    assertThat(historyCount).isGreaterThanOrEqualTo(3);
  }

  // ---- helpers (same flow as the other hard-case ITs) ----

  private String registerAndTopUp(String amount) {
    String phone = "010" + String.format(
        "%09d", Math.abs(UUID.randomUUID().hashCode()) % 1_000_000_000);
    rest.exchange(
        "/auth/register",
        HttpMethod.POST,
        new HttpEntity<>(
            new RegisterRequest("TestCo User", phone, phone + "@mail.com", "secret123"),
            jsonHeaders()),
        String.class);
    var login = rest.exchange(
        "/auth/login",
        HttpMethod.POST,
        new HttpEntity<>(new LoginRequest(phone, "secret123"), jsonHeaders()),
        LoginResponse.class);
    String token = login.getBody().token();

    rest.exchange(
        "/wallet/topup",
        HttpMethod.POST,
        new HttpEntity<>(new TopUpRequest(new BigDecimal(amount), "simulated card"),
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
