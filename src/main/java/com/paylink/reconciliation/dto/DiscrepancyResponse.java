package com.paylink.reconciliation.dto;

import com.paylink.reconciliation.DiscrepancyKind;
import com.paylink.reconciliation.SettlementDiscrepancy;
import io.swagger.v3.oas.annotations.media.Schema;

/** API representation of a single settlement discrepancy (FR-26). */
@Schema(description = "Single reconciliation discrepancy between PayLink and biller settlement CSV")
public record DiscrepancyResponse(
    @Schema(
            description = "Payment reference code",
            example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        String referenceCode,
    @Schema(description = "Discrepancy category", example = "AMOUNT_MISMATCH")
        DiscrepancyKind kind,
    @Schema(description = "PayLink side state/amount", example = "COMPLETED 250.50", nullable = true)
        String paylinkValue,
    @Schema(description = "Settlement CSV side state/amount", example = "PAID 250.00", nullable = true)
        String settlementValue,
    @Schema(
            description = "Human-readable discrepancy summary",
            example = "Amount mismatch: PayLink=COMPLETED 250.50, file=PAID 250.00")
        String details,
    @Schema(description = "Whether the discrepancy has been resolved", example = "false")
        boolean resolved) {

  /** Converts a {@link SettlementDiscrepancy} entity into a response DTO. */
  public static DiscrepancyResponse from(SettlementDiscrepancy entity) {
    return new DiscrepancyResponse(
        entity.getReferenceCode(),
        entity.getKind(),
        entity.getPaylinkValue(),
        entity.getSettlementValue(),
        entity.getDetails(),
        entity.isResolved());
  }
}
