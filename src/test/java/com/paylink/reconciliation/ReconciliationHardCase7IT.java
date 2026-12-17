package com.paylink.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.paylink.account.LoginRequest;
import com.paylink.account.LoginResponse;
import com.paylink.account.RegisterRequest;
import com.paylink.reconciliation.dto.DiscrepancyResponse;
import com.paylink.reconciliation.dto.SettlementReportResponse;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end integration tests for FR-26 hard case 7: settlement file lists a payment that
 * PayLink holds as {@code FAILED} or {@code REFUNDED}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ReconciliationHardCase7IT {

  private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
  private static final UUID ELECTRO_ID =
      UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID ELECTRO_SERVICE_ID =
      UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final LocalDate SETTLEMENT_DATE = LocalDate.of(2026, 12, 15);

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired private TestRestTemplate rest;
  @Autowired private JdbcTemplate jdbc;

  private UUID customerId;
  private UUID walletId;

  @BeforeEach
  void cleanReconciliationStateAndPrepareWallet() {
    jdbc.update("DELETE FROM settlement_discrepancies");
    jdbc.update("DELETE FROM settlement_reports");
    jdbc.update("DELETE FROM audit_log");
    jdbc.update("DELETE FROM ledger_entries");
    jdbc.update("DELETE FROM holds");
    jdbc.update("DELETE FROM payment_status_transitions");
    jdbc.update("DELETE FROM payments");

    String phone =
        "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
    rest.postForEntity(
        "/auth/register",
        new RegisterRequest("Hard Case 7 Customer", phone, phone + "@test.eg", "Strong-pass-123"),
        Void.class);
    customerId =
        jdbc.queryForObject("SELECT id FROM users WHERE phone_number = ?", UUID.class, phone);
    walletId =
        jdbc.queryForObject("SELECT id FROM wallets WHERE user_id = ?", UUID.class, customerId);
  }

  @Test
  void hardCase7_settlementListsPaymentPaylinkHasAsFailed() {
    UUID paymentId =
        insertPayment("HC7-001", "FAILED", new BigDecimal("200.00"), SETTLEMENT_DATE);
    String supportToken = login("01000000001", "ChangeMe-Support-2026");
    String csv = "reference_code,amount,status\nHC7-001,200.00,PAID\n";

    ResponseEntity<SettlementReportResponse> postResponse =
        upload(supportToken, ELECTRO_ID, SETTLEMENT_DATE, csv, SettlementReportResponse.class);

    assertThat(postResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    SettlementReportResponse created = postResponse.getBody();
    assertThat(created).isNotNull();
    assertThat(created.paylinkCount()).isEqualTo(1);
    assertThat(created.settlementCount()).isEqualTo(1);
    assertThat(created.discrepancyCount()).isEqualTo(1);
    assertThat(created.discrepancies())
        .containsExactly(
            new DiscrepancyResponse(
                "HC7-001",
                DiscrepancyKind.STATUS_MISMATCH,
                "FAILED 200.00",
                "PAID 200.00",
                "Status mismatch: PayLink=FAILED 200.00, file=PAID 200.00",
                false));

    ResponseEntity<SettlementReportResponse> getResponse =
        rest.exchange(
            "/api/admin/reconciliation/" + created.id(),
            HttpMethod.GET,
            new HttpEntity<>(bearer(supportToken)),
            SettlementReportResponse.class);

    assertThat(getResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(getResponse.getBody()).isNotNull();
    assertThat(getResponse.getBody().discrepancies())
        .containsExactlyElementsOf(created.discrepancies());

    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM settlement_reports", Integer.class))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM settlement_discrepancies", Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT resolved FROM settlement_discrepancies WHERE report_id = ?",
                Boolean.class,
                created.id()))
        .isFalse();

    Map<String, Object> auditRow =
        jdbc.queryForMap(
            "SELECT who, action, entity_type, entity_id FROM audit_log"
                + " WHERE action = 'RECONCILIATION_GENERATED'");
    assertThat(auditRow.get("who").toString()).startsWith("support:");
    assertThat(auditRow.get("entity_type")).isEqualTo("SettlementReport");
    assertThat(auditRow.get("entity_id")).isEqualTo(created.id().toString());

    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM payments WHERE id = ?", String.class, paymentId))
        .isEqualTo("FAILED");
  }

  @Test
  void hardCase7_refundedPaymentIsAlsoFlagged() {
    UUID paymentId =
        insertPayment("HC7-002", "REFUNDED", new BigDecimal("200.00"), SETTLEMENT_DATE);
    String supportToken = login("01000000001", "ChangeMe-Support-2026");
    String csv = "reference_code,amount,status\nHC7-002,200.00,PAID\n";

    ResponseEntity<SettlementReportResponse> response =
        upload(supportToken, ELECTRO_ID, SETTLEMENT_DATE, csv, SettlementReportResponse.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    SettlementReportResponse body = response.getBody();
    assertThat(body).isNotNull();
    assertThat(body.discrepancies()).hasSize(1);
    DiscrepancyResponse discrepancy = body.discrepancies().get(0);
    assertThat(discrepancy.kind()).isEqualTo(DiscrepancyKind.STATUS_MISMATCH);
    assertThat(discrepancy.referenceCode()).isEqualTo("HC7-002");
    assertThat(discrepancy.paylinkValue()).isEqualTo("REFUNDED 200.00");
    assertThat(discrepancy.settlementValue()).isEqualTo("PAID 200.00");
    assertThat(
            jdbc.queryForObject(
                "SELECT state FROM payments WHERE id = ?", String.class, paymentId))
        .isEqualTo("REFUNDED");
  }

  @Test
  void duplicateUploadReturns409() {
    String supportToken = login("01000000001", "ChangeMe-Support-2026");
    String csv = "reference_code,amount,status\n";

    ResponseEntity<SettlementReportResponse> first =
        upload(supportToken, ELECTRO_ID, SETTLEMENT_DATE, csv, SettlementReportResponse.class);
    ResponseEntity<JsonNode> second =
        upload(supportToken, ELECTRO_ID, SETTLEMENT_DATE, csv, JsonNode.class);

    assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(second.getBody()).isNotNull();
    assertThat(second.getBody().has("error")).isTrue();
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM settlement_reports", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void customerCannotUpload() {
    String phone =
        "010" + String.format("%08d", Math.abs(UUID.randomUUID().hashCode()) % 100_000_000);
    rest.postForEntity(
        "/auth/register",
        new RegisterRequest("Customer User", phone, phone + "@test.eg", "Strong-pass-123"),
        Void.class);
    String customerToken = login(phone, "Strong-pass-123");

    ResponseEntity<JsonNode> response =
        upload(
            customerToken,
            ELECTRO_ID,
            SETTLEMENT_DATE,
            "reference_code,amount,status\n",
            JsonNode.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
  }

  private UUID insertPayment(String ref, String state, BigDecimal amount, LocalDate cairoDate) {
    UUID paymentId = UUID.randomUUID();
    Timestamp createdAt = Timestamp.from(cairoDate.atTime(14, 0).atZone(CAIRO).toInstant());
    jdbc.update(
        "INSERT INTO payments (id, reference_code, customer_id, wallet_id, biller_id, service_id,"
            + " amount, fee_amount, total_amount, state, idempotency_key, created_at, updated_at,"
            + " retry_attempts) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)",
        paymentId,
        ref,
        customerId,
        walletId,
        ELECTRO_ID,
        ELECTRO_SERVICE_ID,
        amount,
        new BigDecimal("2.00"),
        amount.add(new BigDecimal("2.00")),
        state,
        "idem-" + ref,
        createdAt,
        createdAt);
    return paymentId;
  }

  private String login(String phone, String password) {
    ResponseEntity<LoginResponse> login =
        rest.postForEntity("/auth/login", new LoginRequest(phone, password), LoginResponse.class);
    assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
    return login.getBody().token();
  }

  private <T> ResponseEntity<T> upload(
      String token, UUID billerId, LocalDate date, String csvContent, Class<T> responseType) {
    MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
    body.add("billerId", billerId.toString());
    body.add("settlementDate", date.toString());
    body.add(
        "file",
        new ByteArrayResource(csvContent.getBytes(StandardCharsets.UTF_8)) {
          @Override
          public String getFilename() {
            return "settlement.csv";
          }
        });

    HttpHeaders headers = bearer(token);
    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
    return rest.exchange(
        "/api/admin/reconciliation",
        HttpMethod.POST,
        new HttpEntity<>(body, headers),
        responseType);
  }

  private static HttpHeaders bearer(String token) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    return headers;
  }
}
