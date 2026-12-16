package com.paylink.reconciliation;

import com.paylink.catalog.Biller;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Summary of a nightly biller settlement reconciliation run (FR-26). */
@Entity
@Table(
    name = "settlement_reports",
    uniqueConstraints = @UniqueConstraint(columnNames = {"biller_id", "settlement_date"}))
@Getter
@Setter
public class SettlementReport {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "biller_id", nullable = false)
  private Biller biller;

  @Column(name = "settlement_date", nullable = false)
  private LocalDate settlementDate;

  @Column(name = "paylink_count", nullable = false)
  private int paylinkCount;

  @Column(name = "settlement_count", nullable = false)
  private int settlementCount;

  @Column(name = "discrepancy_count", nullable = false)
  private int discrepancyCount;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @OneToMany(mappedBy = "report", cascade = CascadeType.ALL, orphanRemoval = true)
  private List<SettlementDiscrepancy> discrepancies = new ArrayList<>();

  /** For JPA only. */
  protected SettlementReport() {}

  /** Creates a settlement report for a biller and settlement date with summary counts. */
  public SettlementReport(
      Biller biller,
      LocalDate settlementDate,
      int paylinkCount,
      int settlementCount,
      int discrepancyCount) {
    this.biller = biller;
    this.settlementDate = settlementDate;
    this.paylinkCount = paylinkCount;
    this.settlementCount = settlementCount;
    this.discrepancyCount = discrepancyCount;
  }

  /** Attaches a discrepancy row to this report and sets the back-reference. */
  public void addDiscrepancy(SettlementDiscrepancy discrepancy) {
    discrepancy.setReport(this);
    discrepancies.add(discrepancy);
  }

  @PrePersist
  void onCreate() {
    if (createdAt == null) {
      createdAt = Instant.now();
    }
  }
}
