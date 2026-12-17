package com.paylink.wallet;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Access to ledger entries (ERD: ledger_entries). Balances are computed here:
 * a bucket's balance = sum of its CREDIT amounts - sum of its DEBIT amounts.
 */
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

  List<LedgerEntry> findByPaymentIdOrderByCreatedAtAscIdAsc(UUID paymentId);

  /** Newest-first history of one wallet for the customer (FR-3). */
  List<LedgerEntry> findByWalletIdOrderByCreatedAtDescIdDesc(UUID walletId);

  /** Commission entries inside a window; the daily report groups them by biller (FR-28). */
  List<LedgerEntry> findByEntryTypeAndCreatedAtBetweenOrderByCreatedAtAsc(
      LedgerEntryType type, Instant start, Instant end);

  @Query(
      "select coalesce(sum(e.amount), 0) from LedgerEntry e"
          + " where e.wallet.id = :walletId"
          + " and e.balanceBucket = :bucket"
          + " and e.direction = :direction")
  BigDecimal sumAmount(
      @Param("walletId") UUID walletId,
      @Param("bucket") BalanceBucket bucket,
      @Param("direction") EntryDirection direction);
}
