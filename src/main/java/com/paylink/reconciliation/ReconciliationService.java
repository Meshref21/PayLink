package com.paylink.reconciliation;

import com.paylink.payment.Payment;
import java.util.List;

/** Compares PayLink payment records against a biller's settlement file (FR-26). */
public class ReconciliationService {

  /** Compares PayLink payments in a settlement window with rows from the biller's CSV file. */
  public List<Discrepancy> compare(List<Payment> paylinkPayments, List<SettlementRecord> file) {
    throw new UnsupportedOperationException("Not implemented yet");
  }
}
