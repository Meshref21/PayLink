package com.paylink.reconciliation;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.springframework.stereotype.Component;

/** Parses UTF-8 biller settlement CSV streams into {@link SettlementRecord} rows (FR-26). */
@Component
public class SettlementCsvParser {

  /** Result of parsing a settlement CSV stream, collecting valid rows and per-line errors. */
  public record ParseResult(List<SettlementRecord> records, List<String> errors) {}

  /** Parses a UTF-8 CSV stream with header {@code reference_code,amount,status}. */
  public ParseResult parse(InputStream in) throws IOException {
    throw new UnsupportedOperationException("Not implemented yet");
  }
}
