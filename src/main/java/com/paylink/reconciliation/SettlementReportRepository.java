package com.paylink.reconciliation;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for {@link SettlementReport} records (FR-26). */
public interface SettlementReportRepository extends JpaRepository<SettlementReport, UUID> {

  boolean existsByBillerIdAndSettlementDate(UUID billerId, LocalDate settlementDate);
}
