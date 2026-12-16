package com.paylink.reconciliation;

import com.paylink.audit.AuditRecorder;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.exceptions.CatalogNotFoundException;
import com.paylink.exceptions.DuplicateSettlementReportException;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Compares PayLink payment records against a biller's settlement file (FR-26). */
@Service
public class ReconciliationService {

  static final String FILE_STATUS_PAID = "PAID";
  static final String FILE_STATUS_FAILED = "FAILED";

  private static final ZoneId CAIRO_ZONE = ZoneId.of("Africa/Cairo");
  private static final Set<PaymentStatus> EXCLUDED_STATUSES =
      EnumSet.of(PaymentStatus.INITIATED, PaymentStatus.FUNDS_HELD, PaymentStatus.REJECTED);

  private final PaymentRepository payments;
  private final SettlementReportRepository reports;
  private final BillerRepository billers;
  private final AuditRecorder auditRecorder;

  ReconciliationService() {
    this(null, null, null, null);
  }

  /** Creates the service with persistence and audit dependencies for reconciliation runs. */
  @Autowired
  public ReconciliationService(
      PaymentRepository payments,
      SettlementReportRepository reports,
      BillerRepository billers,
      AuditRecorder auditRecorder) {
    this.payments = payments;
    this.reports = reports;
    this.billers = billers;
    this.auditRecorder = auditRecorder;
  }

  /** Runs and persists nightly reconciliation for a biller and settlement date. */
  @Transactional
  public SettlementReport reconcile(
      UUID billerId, LocalDate settlementDate, List<SettlementRecord> file, String actor) {
    Biller biller =
        billers
            .findById(billerId)
            .orElseThrow(() -> new CatalogNotFoundException("Biller not found: " + billerId));
    if (reports.existsByBillerIdAndSettlementDate(billerId, settlementDate)) {
      throw new DuplicateSettlementReportException(billerId, settlementDate);
    }

    Instant from = settlementDate.atStartOfDay(CAIRO_ZONE).toInstant();
    Instant to = settlementDate.plusDays(1).atStartOfDay(CAIRO_ZONE).toInstant();
    List<Payment> windowPayments =
        payments.findForReconciliation(billerId, from, to, EXCLUDED_STATUSES);
    List<Discrepancy> discrepancies = compare(windowPayments, file);

    SettlementReport report =
        new SettlementReport(
            biller, settlementDate, windowPayments.size(), file.size(), discrepancies.size());
    for (Discrepancy item : discrepancies) {
      report.addDiscrepancy(
          new SettlementDiscrepancy(
              item.referenceCode(),
              item.kind(),
              buildDetails(item),
              item.paylinkValue(),
              item.settlementValue()));
    }

    SettlementReport saved;
    try {
      saved = reports.save(report);
      reports.flush();
    } catch (DataIntegrityViolationException e) {
      if (isUniqueConstraintViolation(e)
          || reports.existsByBillerIdAndSettlementDate(billerId, settlementDate)) {
        throw new DuplicateSettlementReportException(billerId, settlementDate);
      }
      throw e;
    }

    String why =
        discrepancies.size() + " discrepancies for " + biller.getCode() + " on " + settlementDate;
    auditRecorder.record(
        actor, "RECONCILIATION_GENERATED", why, "SettlementReport", saved.getId().toString());
    return saved;
  }

  /** Loads a settlement report with its biller and discrepancies by id. */
  @Transactional(readOnly = true)
  public SettlementReport getReport(UUID id) {
    return reports
        .findWithDiscrepanciesById(id)
        .orElseThrow(() -> new CatalogNotFoundException("Settlement report not found: " + id));
  }

  /** Compares PayLink payments in a settlement window with rows from the biller's CSV file. */
  public List<Discrepancy> compare(List<Payment> paylinkPayments, List<SettlementRecord> file) {
    Map<String, SettlementRecord> fileByRef = indexFile(file);
    Map<String, Payment> paylinkByRef = indexPaylink(paylinkPayments);

    List<Discrepancy> discrepancies = new ArrayList<>();
    discrepancies.addAll(findPaylinkSideDiscrepancies(paylinkByRef, fileByRef));
    discrepancies.addAll(findFileOnlyDiscrepancies(fileByRef, paylinkByRef));
    return discrepancies;
  }

  private static boolean isUniqueConstraintViolation(Throwable error) {
    for (Throwable cur = error; cur != null; cur = cur.getCause()) {
      if (cur instanceof ConstraintViolationException cve && "23505".equals(cve.getSQLState())) {
        return true;
      }
      if (cur instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
        return true;
      }
    }
    return false;
  }

  private static String buildDetails(Discrepancy discrepancy) {
    return switch (discrepancy.kind()) {
      case MISSING_ON_BILLER ->
          "Present in PayLink (" + discrepancy.paylinkValue() + ") but missing in file";
      case MISSING_ON_PAYLINK ->
          "Present in file (" + discrepancy.settlementValue() + ") but missing in PayLink";
      case AMOUNT_MISMATCH ->
          "Amount mismatch: PayLink="
              + discrepancy.paylinkValue()
              + ", file="
              + discrepancy.settlementValue();
      case STATUS_MISMATCH ->
          "Status mismatch: PayLink="
              + discrepancy.paylinkValue()
              + ", file="
              + discrepancy.settlementValue();
    };
  }

  private static Map<String, SettlementRecord> indexFile(List<SettlementRecord> file) {
    Map<String, SettlementRecord> fileByRef = new LinkedHashMap<>();
    for (SettlementRecord row : file) {
      fileByRef.putIfAbsent(row.referenceCode(), row);
    }
    return fileByRef;
  }

  private static Map<String, Payment> indexPaylink(List<Payment> paylinkPayments) {
    Map<String, Payment> paylinkByRef = new LinkedHashMap<>();
    for (Payment payment : paylinkPayments) {
      paylinkByRef.putIfAbsent(payment.getReferenceCode(), payment);
    }
    return paylinkByRef;
  }

  private static List<Discrepancy> findPaylinkSideDiscrepancies(
      Map<String, Payment> paylinkByRef, Map<String, SettlementRecord> fileByRef) {
    List<Discrepancy> discrepancies = new ArrayList<>();
    for (Payment payment : paylinkByRef.values()) {
      if (isIgnored(payment.getStatus())) {
        continue;
      }
      SettlementRecord row = fileByRef.get(payment.getReferenceCode());
      if (row == null) {
        if (!paylinkSaysNotPaid(payment.getStatus())) {
          discrepancies.add(
              new Discrepancy(
                  payment.getReferenceCode(),
                  DiscrepancyKind.MISSING_ON_BILLER,
                  formatPaylinkValue(payment),
                  null));
        }
        continue;
      }
      compareMatched(payment, row).ifPresent(discrepancies::add);
    }
    return discrepancies;
  }

  private static List<Discrepancy> findFileOnlyDiscrepancies(
      Map<String, SettlementRecord> fileByRef, Map<String, Payment> paylinkByRef) {
    List<Discrepancy> discrepancies = new ArrayList<>();
    for (SettlementRecord row : fileByRef.values()) {
      if (!paylinkByRef.containsKey(row.referenceCode())) {
        discrepancies.add(
            new Discrepancy(
                row.referenceCode(),
                DiscrepancyKind.MISSING_ON_PAYLINK,
                null,
                formatSettlementValue(row)));
      }
    }
    return discrepancies;
  }

  private static Optional<Discrepancy> compareMatched(Payment payment, SettlementRecord row) {
    if (payment.getAmount().compareTo(row.amount()) != 0) {
      return Optional.of(
          new Discrepancy(
              payment.getReferenceCode(),
              DiscrepancyKind.AMOUNT_MISMATCH,
              formatPaylinkValue(payment),
              formatSettlementValue(row)));
    }
    boolean paylinkNotPaid = paylinkSaysNotPaid(payment.getStatus());
    boolean fileNotPaid = FILE_STATUS_FAILED.equals(row.status());
    if (paylinkNotPaid != fileNotPaid) {
      return Optional.of(
          new Discrepancy(
              payment.getReferenceCode(),
              DiscrepancyKind.STATUS_MISMATCH,
              formatPaylinkValue(payment),
              formatSettlementValue(row)));
    }
    return Optional.empty();
  }

  private static boolean paylinkSaysNotPaid(PaymentStatus status) {
    return status == PaymentStatus.FAILED || status == PaymentStatus.REFUNDED;
  }

  private static boolean isIgnored(PaymentStatus status) {
    return status == PaymentStatus.INITIATED
        || status == PaymentStatus.FUNDS_HELD
        || status == PaymentStatus.REJECTED;
  }

  private static String formatPaylinkValue(Payment payment) {
    return payment.getStatus().name() + " " + payment.getAmount().toPlainString();
  }

  private static String formatSettlementValue(SettlementRecord row) {
    return row.status() + " " + row.amount().toPlainString();
  }
}
