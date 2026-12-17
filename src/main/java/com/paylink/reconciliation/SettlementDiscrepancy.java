package com.paylink.reconciliation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Single mismatch or missing payment identified during reconciliation (FR-26). */
@Entity
@Table(name = "settlement_discrepancies")
@Getter
@Setter
public class SettlementDiscrepancy {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "report_id", nullable = false)
  private SettlementReport report;

  @Column(name = "reference_code", nullable = false, length = 64)
  private String referenceCode;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private DiscrepancyKind kind;

  @Column(columnDefinition = "text")
  private String details;

  @Column(name = "paylink_value", length = 100)
  private String paylinkValue;

  @Column(name = "settlement_value", length = 100)
  private String settlementValue;

  @Column(nullable = false)
  private boolean resolved;

  /** For JPA only. */
  protected SettlementDiscrepancy() {}

  /** Creates an unresolved discrepancy row for a settlement report. */
  public SettlementDiscrepancy(
      String referenceCode,
      DiscrepancyKind kind,
      String details,
      String paylinkValue,
      String settlementValue) {
    this.referenceCode = referenceCode;
    this.kind = kind;
    this.details = details;
    this.paylinkValue = paylinkValue;
    this.settlementValue = settlementValue;
  }
}
