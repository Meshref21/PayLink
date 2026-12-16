package com.paylink.reconciliation;

import com.paylink.reconciliation.dto.SettlementReportResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Admin and support endpoints for biller settlement reconciliation (FR-26). */
@RestController
@RequestMapping("/api/admin/reconciliation")
public class ReconciliationController {

  private final ReconciliationService reconciliationService;
  private final SettlementCsvParser csvParser;

  /**
   * Creates the controller backed by {@link ReconciliationService} and {@link SettlementCsvParser}.
   */
  public ReconciliationController(
      ReconciliationService reconciliationService, SettlementCsvParser csvParser) {
    this.reconciliationService = reconciliationService;
    this.csvParser = csvParser;
  }

  /** Uploads a biller's settlement CSV for a date and returns the reconciliation report. */
  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT')")
  @Operation(summary = "Upload a settlement CSV and generate a reconciliation report")
  public SettlementReportResponse upload(
      @RequestParam("billerId") UUID billerId,
      @RequestParam("settlementDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate settlementDate,
      @RequestPart("file") MultipartFile file,
      @AuthenticationPrincipal Jwt principal,
      Authentication authentication)
      throws IOException {
    throw new UnsupportedOperationException("Not implemented yet");
  }

  /** Fetches a reconciliation report and its discrepancies by id. */
  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT')")
  @Operation(summary = "Get a reconciliation report by id")
  public SettlementReportResponse getById(@PathVariable UUID id) {
    throw new UnsupportedOperationException("Not implemented yet");
  }
}
