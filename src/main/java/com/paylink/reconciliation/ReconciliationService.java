package com.paylink.reconciliation;

import com.paylink.audit.AuditRecorder;
import com.paylink.catalog.BillerRepository;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Compares PayLink payment records against a biller's settlement file (FR-26). */
@Service
public class ReconciliationService {

  static final String FILE_STATUS_PAID = "PAID";
  static final String FILE_STATUS_FAILED = "FAILED";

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
  public SettlementReport reconcile(
      UUID billerId, LocalDate settlementDate, List<SettlementRecord> file, String actor) {
    throw new UnsupportedOperationException("Not implemented yet");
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
