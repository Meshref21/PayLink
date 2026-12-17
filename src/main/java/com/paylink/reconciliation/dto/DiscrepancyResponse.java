package com.paylink.reconciliation.dto;

import com.paylink.reconciliation.DiscrepancyKind;
import com.paylink.reconciliation.SettlementDiscrepancy;

/** API representation of a single settlement discrepancy (FR-26). */
public record DiscrepancyResponse(
    String referenceCode,
    DiscrepancyKind kind,
    String paylinkValue,
    String settlementValue,
    String details,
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
