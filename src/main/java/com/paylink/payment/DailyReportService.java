package com.paylink.payment;

import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.wallet.LedgerEntry;
import com.paylink.wallet.LedgerEntryRepository;
import com.paylink.wallet.LedgerEntryType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-28: an admin's daily financial report, computed from the ledger and payment
 * records — total payment count, service fees earned, agent commissions paid and
 * failed payments, grouped per biller.
 *
 * <p>Fees come from the payments' own {@code fee_amount} (charged exactly once, at
 * completion). Commissions come from {@code COMMISSION} ledger entries in the window,
 * mapped back to their payment and biller — the credited amount is historical truth,
 * independent of what the commission rate is today.</p>
 */
@Service
public class DailyReportService {

  /** One biller's day: counts and money sums (EGP). */
  public record DailyReportRow(
          UUID billerId,
          String billerName,
          long paymentCount,
          BigDecimal feesEarned,
          BigDecimal commissionsPaid,
          long failedCount) {
  }

  /** The full day's report. */
  public record DailyReportResponse(LocalDate date, List<DailyReportRow> rows) {
  }

  private static final String NO_BILLER_NAME = "(no biller)";

  private final PaymentRepository payments;
  private final LedgerEntryRepository ledgerEntries;
  private final BillerRepository billers;

  /** Creates the report service over the payment, ledger and catalog repositories. */
  public DailyReportService(
      PaymentRepository payments,
      LedgerEntryRepository ledgerEntries,
      BillerRepository billers) {
    this.payments = payments;
    this.ledgerEntries = ledgerEntries;
    this.billers = billers;
  }

  /** Builds the report for one UTC calendar day. */
  @Transactional(readOnly = true)
  public DailyReportResponse dailyReport(LocalDate date) {
    Instant from = date.atStartOfDay(ZoneOffset.UTC).toInstant();
    Instant to = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

    Map<UUID, BigDecimal> commissionsByBiller = commissionsByBiller(from, to);

    Map<UUID, DailyReportRow> rowsByBiller = new HashMap<>();
    for (Payment payment : payments.findByCreatedAtBetweenOrderByCreatedAtAsc(from, to)) {
      UUID billerId = payment.getBiller() != null ? payment.getBiller().getId() : null;
      DailyReportRow row = rowsByBiller.computeIfAbsent(
          billerId, id -> emptyRow(id, nameOf(id)));
      boolean failed = payment.getStatus() == PaymentStatus.FAILED;
      BigDecimal fees = payment.getStatus() == PaymentStatus.COMPLETED
          ? payment.getFeeAmount()
          : BigDecimal.ZERO;
      rowsByBiller.put(billerId, new DailyReportRow(
          row.billerId(),
          row.billerName(),
          row.paymentCount() + 1,
          row.feesEarned().add(fees),
          row.commissionsPaid(),
          row.failedCount() + (failed ? 1 : 0)));
    }
    commissionsByBiller.forEach((billerId, amount) -> rowsByBiller.compute(
        billerId, (id, row) -> {
          DailyReportRow base = row != null ? row : emptyRow(id, nameOf(id));
          return new DailyReportRow(
              base.billerId(), base.billerName(), base.paymentCount(), base.feesEarned(),
              base.commissionsPaid().add(amount), base.failedCount());
        }));

    List<DailyReportRow> rows = new ArrayList<>(rowsByBiller.values());
    rows.sort(Comparator.comparing(DailyReportRow::billerName));
    return new DailyReportResponse(date, List.copyOf(rows));
  }

  private Map<UUID, BigDecimal> commissionsByBiller(Instant from, Instant to) {
    Map<UUID, BigDecimal> result = new HashMap<>();
    for (LedgerEntry entry : ledgerEntries.findByEntryTypeAndCreatedAtBetweenOrderByCreatedAtAsc(
        LedgerEntryType.COMMISSION, from, to)) {
      if (entry.getPaymentId() == null) {
        continue;
      }
      payments.findById(entry.getPaymentId()).ifPresent(payment -> {
        UUID billerId = payment.getBiller() != null ? payment.getBiller().getId() : null;
        result.merge(billerId, entry.getAmount(), BigDecimal::add);
      });
    }
    return result;
  }

  private DailyReportRow emptyRow(UUID billerId, String billerName) {
    return new DailyReportRow(billerId, billerName, 0, BigDecimal.ZERO, BigDecimal.ZERO, 0);
  }

  private String nameOf(UUID billerId) {
    if (billerId == null) {
      return NO_BILLER_NAME;
    }
    return billers.findById(billerId).map(Biller::getName).orElse("Unknown biller");
  }
}
