package com.paylink.reconciliation.dto;

import com.paylink.reconciliation.SettlementReport;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** API representation of a settlement reconciliation report (FR-26). */
public record SettlementReportResponse(
    UUID id,
    UUID billerId,
    LocalDate settlementDate,
    Instant createdAt,
    int paylinkCount,
    int settlementCount,
    int discrepancyCount,
    List<DiscrepancyResponse> discrepancies,
    List<String> parseErrors) {

  /** Converts a {@link SettlementReport} entity and parse errors into a response DTO. */
  public static SettlementReportResponse from(SettlementReport report, List<String> parseErrors) {
    List<DiscrepancyResponse> items =
        report.getDiscrepancies().stream().map(DiscrepancyResponse::from).toList();
    return new SettlementReportResponse(
        report.getId(),
        report.getBiller().getId(),
        report.getSettlementDate(),
        report.getCreatedAt(),
        report.getPaylinkCount(),
        report.getSettlementCount(),
        report.getDiscrepancyCount(),
        items,
        parseErrors == null ? List.of() : List.copyOf(parseErrors));
  }
}
