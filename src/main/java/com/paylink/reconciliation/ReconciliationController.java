package com.paylink.reconciliation;

import com.paylink.exceptions.ErrorResponse;
import com.paylink.reconciliation.dto.SettlementReportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;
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
@Tag(name = "Reconciliation")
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
  @Operation(
      summary = "Upload a settlement CSV and generate a reconciliation report",
      description =
          "Parses a settlement CSV (max 2MB) for the given biller and Africa/Cairo date, compares "
              + "it against PayLink payments, and persists discrepancies (ADMIN or SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Reconciliation report generated",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = SettlementReportResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Empty file, invalid CSV header, or invalid billerId/date",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have ADMIN or SUPPORT role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Biller not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "409",
        description = "Settlement report already exists for this biller and date",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "413",
        description = "Uploaded CSV file exceeds maximum allowed size (2MB)",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public SettlementReportResponse upload(
      @Parameter(
              description = "Biller UUID",
              example = "10000000-0000-0000-0000-000000000001")
          @RequestParam("billerId")
          UUID billerId,
      @Parameter(description = "Settlement date (YYYY-MM-DD)", example = "2026-12-18")
          @RequestParam("settlementDate")
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate settlementDate,
      @Parameter(description = "Settlement CSV file (reference_code,amount,status)")
          @RequestPart("file")
          MultipartFile file,
      @AuthenticationPrincipal Jwt principal,
      Authentication authentication)
      throws IOException {
    if (file == null || file.isEmpty()) {
      throw new IllegalArgumentException("Settlement CSV file must not be empty");
    }
    SettlementCsvParser.ParseResult parsed;
    try (InputStream in = file.getInputStream()) {
      parsed = csvParser.parse(in);
    }
    if (!parsed.headerValid()) {
      String message =
          parsed.errors().isEmpty()
              ? "Invalid settlement CSV header"
              : String.join("; ", parsed.errors());
      throw new IllegalArgumentException(message);
    }
    SettlementReport report =
        reconciliationService.reconcile(
            billerId, settlementDate, parsed.records(), actorOf(principal, authentication));
    return SettlementReportResponse.from(report, parsed.errors());
  }

  /** Fetches a reconciliation report and its discrepancies by id. */
  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT')")
  @Operation(
      summary = "Get a reconciliation report by id",
      description =
          "Retrieves a persisted settlement reconciliation report and its discrepancies "
              + "(ADMIN or SUPPORT only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Reconciliation report returned",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = SettlementReportResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid report UUID",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have ADMIN or SUPPORT role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Settlement report not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public SettlementReportResponse getById(
      @Parameter(
              description = "Reconciliation report UUID",
              example = "8a2f1d10-1234-4567-89ab-000000000001")
          @PathVariable
          UUID id) {
    return SettlementReportResponse.from(reconciliationService.getReport(id), List.of());
  }

  private static String actorOf(Jwt principal, Authentication authentication) {
    String subject = principal.getSubject();
    boolean isSupport =
        authentication != null
            && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_SUPPORT".equals(a.getAuthority()));
    boolean isAdmin =
        authentication != null
            && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    if (isSupport && !isAdmin) {
      return "support:" + subject;
    }
    return "admin:" + subject;
  }
}
