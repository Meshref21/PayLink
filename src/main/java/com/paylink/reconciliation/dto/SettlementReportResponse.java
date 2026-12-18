package com.paylink.reconciliation.dto;

import com.paylink.reconciliation.SettlementReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** API representation of a settlement reconciliation report (FR-26). */
@Schema(description = "Biller settlement reconciliation report")
public record SettlementReportResponse(
    @Schema(
            description = "Report UUID",
            example = "8a2f1d10-1234-4567-89ab-000000000001")
        UUID id,
    @Schema(
            description = "Biller UUID",
            example = "10000000-0000-0000-0000-000000000001")
        UUID billerId,
    @Schema(description = "Settlement date (Africa/Cairo)", example = "2026-12-18")
        LocalDate settlementDate,
    @Schema(description = "Report generation timestamp", example = "2026-12-18T23:59:00Z")
        Instant createdAt,
    @Schema(description = "Number of PayLink payments in window", example = "10")
        int paylinkCount,
    @Schema(description = "Number of parsed rows in settlement CSV", example = "10")
        int settlementCount,
    @Schema(description = "Number of detected discrepancies", example = "1")
        int discrepancyCount,
    @Schema(description = "Detected discrepancies") List<DiscrepancyResponse> discrepancies,
    @Schema(description = "Non-fatal row-level CSV parse errors") List<String> parseErrors) {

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
