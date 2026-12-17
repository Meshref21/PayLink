package com.paylink.payment;

import io.swagger.v3.oas.annotations.Operation;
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
public class AdminReportController {

  private final DailyReportService reportService;

  /** Creates the controller backed by {@link DailyReportService}. */
  public AdminReportController(DailyReportService reportService) {
    this.reportService = reportService;
  }

  /** Daily financial report for one UTC date (defaults to today). */
  @GetMapping("/daily")
  @ResponseStatus(HttpStatus.OK)
  @Operation(summary = "Daily totals: payments, fees, commissions, failures per biller (FR-28)")
  public DailyReportService.DailyReportResponse dailyReport(
      @RequestParam(required = false)
      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
      LocalDate date) {
    LocalDate day = date != null ? date : LocalDate.now(ZoneOffset.UTC);
    return reportService.dailyReport(day);
  }
}
