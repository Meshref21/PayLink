package com.paylink.payment;

import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin reporting endpoint (FR-28): daily totals for payments, fees earned,
 * commissions paid and failures per biller, computed from the ledger and payments.
 */
@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Reconciliation")
public class AdminReportController {

  private final DailyReportService reportService;

  /** Creates the controller backed by {@link DailyReportService}. */
  public AdminReportController(DailyReportService reportService) {
    this.reportService = reportService;
  }

  /** Daily financial report for one UTC date (defaults to today). */
  @GetMapping("/daily")
  @ResponseStatus(HttpStatus.OK)
  @Operation(
      summary = "Daily totals: payments, fees, commissions, failures per biller",
      description =
          "Returns daily payment counts, service fees earned, agent commissions paid, and "
              + "failures per biller for one UTC date (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Daily report returned",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = DailyReportService.DailyReportResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid date query parameter",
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
        description = "Caller does not have ADMIN role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public DailyReportService.DailyReportResponse dailyReport(
      @Parameter(description = "UTC date (YYYY-MM-DD, defaults to today)", example = "2026-12-18")
          @RequestParam(required = false)
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    LocalDate day = date != null ? date : LocalDate.now(ZoneOffset.UTC);
    return reportService.dailyReport(day);
  }
}
