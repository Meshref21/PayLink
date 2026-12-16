package com.paylink.reconciliation;

import com.paylink.payment.Payment;
import com.paylink.payment.PaymentStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compares PayLink payment records against a biller's settlement file (FR-26). */
public class ReconciliationService {

  /** Compares PayLink payments in a settlement window with rows from the biller's CSV file. */
  public List<Discrepancy> compare(List<Payment> paylinkPayments, List<SettlementRecord> file) {
    Map<String, SettlementRecord> fileByRef = new LinkedHashMap<>();
    for (SettlementRecord row : file) {
      fileByRef.putIfAbsent(row.referenceCode(), row);
    }

    Map<String, Payment> paylinkByRef = new LinkedHashMap<>();
    for (Payment payment : paylinkPayments) {
      paylinkByRef.putIfAbsent(payment.getReferenceCode(), payment);
    }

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
      Discrepancy mismatch = compareMatched(payment, row);
      if (mismatch != null) {
        discrepancies.add(mismatch);
      }
    }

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

  private static Discrepancy compareMatched(Payment payment, SettlementRecord row) {
    if (payment.getAmount().compareTo(row.amount()) != 0) {
      return new Discrepancy(
          payment.getReferenceCode(),
          DiscrepancyKind.AMOUNT_MISMATCH,
          formatPaylinkValue(payment),
          formatSettlementValue(row));
    }
    boolean paylinkNotPaid = paylinkSaysNotPaid(payment.getStatus());
    boolean fileNotPaid = "FAILED".equals(row.status());
    if (paylinkNotPaid != fileNotPaid) {
      return new Discrepancy(
          payment.getReferenceCode(),
          DiscrepancyKind.STATUS_MISMATCH,
          formatPaylinkValue(payment),
          formatSettlementValue(row));
    }
    return null;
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
