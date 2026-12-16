package com.paylink.reconciliation;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for {@link SettlementReport} records (FR-26). */
public interface SettlementReportRepository extends JpaRepository<SettlementReport, UUID> {

  boolean existsByBillerIdAndSettlementDate(UUID billerId, LocalDate settlementDate);

  /** Loads a report together with its biller and discrepancies to avoid lazy-load issues. */
  @Query(
      "select distinct r from SettlementReport r"
          + " join fetch r.biller"
          + " left join fetch r.discrepancies"
          + " where r.id = :id")
  Optional<SettlementReport> findWithDiscrepanciesById(@Param("id") UUID id);
}
