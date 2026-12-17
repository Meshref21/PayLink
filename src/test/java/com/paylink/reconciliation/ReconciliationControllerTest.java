package com.paylink.reconciliation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.catalog.Biller;
import com.paylink.config.SecurityConfig;
import com.paylink.exceptions.CatalogNotFoundException;
import com.paylink.exceptions.DuplicateSettlementReportException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@WebMvcTest(ReconciliationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class ReconciliationControllerTest {

  private static final UUID ADMIN_ID = UUID.randomUUID();
  private static final UUID SUPPORT_ID = UUID.randomUUID();
  private static final UUID CUSTOMER_ID = UUID.randomUUID();
  private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

  @Autowired private MockMvc mvc;

  @MockBean private ReconciliationService reconciliationService;
  @MockBean private SettlementCsvParser csvParser;

  @Test
  void uploadAsAdminReturns201() throws Exception {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    UUID reportId = UUID.randomUUID();
    SettlementReport report = buildReport(reportId, biller, 1, 1, 0);
    List<SettlementRecord> records =
        List.of(new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"));

    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(new SettlementCsvParser.ParseResult(records, List.of()));
    when(reconciliationService.reconcile(
            eq(biller.getId()), eq(DATE), eq(records), eq("admin:" + ADMIN_ID)))
        .thenReturn(report);

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\nPAY-1,100.00,PAID\n"))
                .param("billerId", biller.getId().toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(reportId.toString()))
        .andExpect(jsonPath("$.billerId").value(biller.getId().toString()))
        .andExpect(jsonPath("$.settlementDate").value(DATE.toString()))
        .andExpect(jsonPath("$.paylinkCount").value(1))
        .andExpect(jsonPath("$.settlementCount").value(1))
        .andExpect(jsonPath("$.discrepancyCount").value(0))
        .andExpect(jsonPath("$.parseErrors").isEmpty());
  }

  @Test
  void uploadAsSupportReturns201() throws Exception {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    UUID reportId = UUID.randomUUID();
    SettlementReport report = buildReport(reportId, biller, 0, 0, 0);

    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(new SettlementCsvParser.ParseResult(List.of(), List.of()));
    when(reconciliationService.reconcile(
            eq(biller.getId()), eq(DATE), anyList(), eq("support:" + SUPPORT_ID)))
        .thenReturn(report);

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", biller.getId().toString())
                .param("settlementDate", DATE.toString())
                .with(supportJwt()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(reportId.toString()));

    verify(reconciliationService)
        .reconcile(eq(biller.getId()), eq(DATE), anyList(), eq("support:" + SUPPORT_ID));
  }

  @Test
  void uploadAsCustomerReturns403() throws Exception {
    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", UUID.randomUUID().toString())
                .param("settlementDate", DATE.toString())
                .with(customerJwt()))
        .andExpect(status().isForbidden());

    verifyNoInteractions(csvParser, reconciliationService);
  }

  @Test
  void uploadWithoutTokenReturns401() throws Exception {
    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", UUID.randomUUID().toString())
                .param("settlementDate", DATE.toString()))
        .andExpect(status().isUnauthorized());

    verifyNoInteractions(csvParser, reconciliationService);
  }

  @Test
  void uploadEmptyFileReturns400() throws Exception {
    MockMultipartFile empty =
        new MockMultipartFile("file", "empty.csv", "text/csv", new byte[0]);

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(empty)
                .param("billerId", UUID.randomUUID().toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(reconciliationService);
  }

  @Test
  void uploadWithParseErrorsReturnsThemInResponse() throws Exception {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    UUID reportId = UUID.randomUUID();
    SettlementReport report = buildReport(reportId, biller, 1, 1, 0);
    List<SettlementRecord> records =
        List.of(new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"));
    List<String> parseErrors = List.of("Line 3: invalid amount");

    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(new SettlementCsvParser.ParseResult(records, parseErrors));
    when(reconciliationService.reconcile(
            eq(biller.getId()), eq(DATE), eq(records), eq("admin:" + ADMIN_ID)))
        .thenReturn(report);

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\nPAY-1,100.00,PAID\nPAY-2,bad,PAID\n"))
                .param("billerId", biller.getId().toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.parseErrors[0]").value("Line 3: invalid amount"));
  }

  @Test
  void uploadDuplicateReturns409() throws Exception {
    UUID billerId = UUID.randomUUID();
    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(new SettlementCsvParser.ParseResult(List.of(), List.of()));
    when(reconciliationService.reconcile(eq(billerId), eq(DATE), anyList(), any()))
        .thenThrow(new DuplicateSettlementReportException(billerId, DATE));

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", billerId.toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void uploadUnknownBillerReturns404() throws Exception {
    UUID billerId = UUID.randomUUID();
    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(new SettlementCsvParser.ParseResult(List.of(), List.of()));
    when(reconciliationService.reconcile(eq(billerId), eq(DATE), anyList(), any()))
        .thenThrow(new CatalogNotFoundException("Biller not found: " + billerId));

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", billerId.toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void getExistingReportReturns200() throws Exception {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    UUID reportId = UUID.randomUUID();
    SettlementReport report = buildReport(reportId, biller, 2, 2, 1);
    report.addDiscrepancy(
        new SettlementDiscrepancy(
            "A2",
            DiscrepancyKind.STATUS_MISMATCH,
            "Status mismatch: PayLink=FAILED 200.00, file=PAID 200.00",
            "FAILED 200.00",
            "PAID 200.00"));

    when(reconciliationService.getReport(reportId)).thenReturn(report);

    mvc.perform(get("/api/admin/reconciliation/" + reportId).with(supportJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(reportId.toString()))
        .andExpect(jsonPath("$.billerId").value(biller.getId().toString()))
        .andExpect(jsonPath("$.paylinkCount").value(2))
        .andExpect(jsonPath("$.settlementCount").value(2))
        .andExpect(jsonPath("$.discrepancyCount").value(1))
        .andExpect(jsonPath("$.discrepancies[0].referenceCode").value("A2"))
        .andExpect(jsonPath("$.discrepancies[0].kind").value("STATUS_MISMATCH"))
        .andExpect(jsonPath("$.discrepancies[0].resolved").value(false));
  }

  @Test
  void getMissingReportReturns404() throws Exception {
    UUID reportId = UUID.randomUUID();
    when(reconciliationService.getReport(reportId))
        .thenThrow(new CatalogNotFoundException("Settlement report not found: " + reportId));

    mvc.perform(get("/api/admin/reconciliation/" + reportId).with(adminJwt()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void getAsCustomerReturns403() throws Exception {
    mvc.perform(get("/api/admin/reconciliation/" + UUID.randomUUID()).with(customerJwt()))
        .andExpect(status().isForbidden());

    verifyNoInteractions(reconciliationService);
  }

  @Test
  void invalidBillerIdOrDateReturns400() throws Exception {
    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", "not-a-uuid")
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isBadRequest());

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", UUID.randomUUID().toString())
                .param("settlementDate", "15-06-2026")
                .with(adminJwt()))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(reconciliationService);
  }

  @Test
  void validHeaderWithAllBadRowsReturns201() throws Exception {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    UUID reportId = UUID.randomUUID();
    SettlementReport report = buildReport(reportId, biller, 1, 0, 1);
    List<String> parseErrors = List.of("Line 2: invalid amount");

    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(new SettlementCsvParser.ParseResult(List.of(), parseErrors, true));
    when(reconciliationService.reconcile(
            eq(biller.getId()), eq(DATE), eq(List.of()), eq("admin:" + ADMIN_ID)))
        .thenReturn(report);

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\nPAY-1,bad,PAID\n"))
                .param("billerId", biller.getId().toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.paylinkCount").value(1))
        .andExpect(jsonPath("$.settlementCount").value(0))
        .andExpect(jsonPath("$.discrepancyCount").value(1))
        .andExpect(jsonPath("$.parseErrors[0]").value("Line 2: invalid amount"));
  }

  @Test
  void badHeaderReturns400() throws Exception {
    when(csvParser.parse(any(InputStream.class)))
        .thenReturn(
            new SettlementCsvParser.ParseResult(
                List.of(), List.of("Line 1: invalid header"), false));

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("wrong,header,cols\n"))
                .param("billerId", UUID.randomUUID().toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Line 1: invalid header"));

    verifyNoInteractions(reconciliationService);
  }

  @Test
  void oversizedUploadReturns413() throws Exception {
    when(csvParser.parse(any(InputStream.class)))
        .thenThrow(new MaxUploadSizeExceededException(2_097_152L));

    mvc.perform(
            multipart("/api/admin/reconciliation")
                .file(csvFile("reference_code,amount,status\n"))
                .param("billerId", UUID.randomUUID().toString())
                .param("settlementDate", DATE.toString())
                .with(adminJwt()))
        .andExpect(status().isPayloadTooLarge())
        .andExpect(jsonPath("$.error").exists());

    verifyNoInteractions(reconciliationService);
  }

  private static SettlementReport buildReport(
      UUID reportId, Biller biller, int paylinkCount, int settlementCount, int discrepancyCount) {
    SettlementReport report =
        new SettlementReport(biller, DATE, paylinkCount, settlementCount, discrepancyCount);
    report.setId(reportId);
    report.setCreatedAt(Instant.parse("2026-06-16T01:00:00Z"));
    return report;
  }

  private static MockMultipartFile csvFile(String content) {
    return new MockMultipartFile(
        "file", "settlement.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
  }

  private static JwtRequestPostProcessor adminJwt() {
    return jwt()
        .jwt(token -> token.subject(ADMIN_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private static JwtRequestPostProcessor supportJwt() {
    return jwt()
        .jwt(token -> token.subject(SUPPORT_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_SUPPORT"));
  }

  private static JwtRequestPostProcessor customerJwt() {
    return jwt()
        .jwt(token -> token.subject(CUSTOMER_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
  }
}
