package com.paylink.exceptions;

import java.time.LocalDate;
import java.util.UUID;

/** Thrown when a settlement report already exists for a biller and date (FR-26). */
public class DuplicateSettlementReportException extends RuntimeException {

  /** Creates an exception naming the duplicate biller and settlement date. */
  public DuplicateSettlementReportException(UUID billerId, LocalDate settlementDate) {
    super(
        "Settlement report already exists for biller "
            + billerId
            + " on "
            + settlementDate);
  }

  /** Creates an exception with an explicit message. */
  public DuplicateSettlementReportException(String message) {
    super(message);
  }
}
