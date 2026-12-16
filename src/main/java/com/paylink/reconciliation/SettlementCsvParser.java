package com.paylink.reconciliation;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Parses UTF-8 biller settlement CSV streams into {@link SettlementRecord} rows (FR-26). */
@Component
public class SettlementCsvParser {

  private static final String UTF8_BOM = "\uFEFF";
  private static final int MAX_REFERENCE_LENGTH = 64;
  private static final int MAX_AMOUNT_PRECISION = 12;
  private static final int MAX_AMOUNT_SCALE = 2;
  private static final int MAX_AMOUNT_TEXT_LENGTH = 30;
  private static final int MAX_DATA_ROWS = 50_000;
  private static final Pattern PLAIN_DECIMAL = Pattern.compile("^[+-]?\\d+(\\.\\d+)?$");

  /** Result of parsing a settlement CSV stream, collecting valid rows and per-line errors. */
  public record ParseResult(
      List<SettlementRecord> records, List<String> errors, boolean headerValid) {

    /** Convenience constructor defaulting {@code headerValid} to {@code true}. */
    public ParseResult(List<SettlementRecord> records, List<String> errors) {
      this(records, errors, true);
    }
  }

  /** Parses a UTF-8 CSV stream with header {@code reference_code,amount,status}. */
  public ParseResult parse(InputStream in) throws IOException {
    BufferedReader reader =
        new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    String headerLine = reader.readLine();
    if (headerLine == null) {
      return new ParseResult(List.of(), List.of(), false);
    }
    if (headerLine.startsWith(UTF8_BOM)) {
      headerLine = headerLine.substring(1);
    }
    if (!isValidHeader(headerLine)) {
      return new ParseResult(List.of(), List.of("Line 1: invalid header"), false);
    }

    List<SettlementRecord> records = new ArrayList<>();
    List<String> errors = new ArrayList<>();
    int lineNumber = 1;
    int dataRows = 0;
    String line;
    while ((line = reader.readLine()) != null) {
      lineNumber++;
      if (line.isBlank()) {
        continue;
      }
      if (dataRows >= MAX_DATA_ROWS) {
        errors.add("Line " + lineNumber + ": too many rows");
        break;
      }
      dataRows++;
      parseRow(line, lineNumber, records, errors);
    }
    return new ParseResult(List.copyOf(records), List.copyOf(errors), true);
  }

  private static void parseRow(
      String line, int lineNumber, List<SettlementRecord> records, List<String> errors) {
    String[] cols = line.split(",", -1);
    if (cols.length != 3) {
      errors.add("Line " + lineNumber + ": expected 3 columns");
      return;
    }

    String referenceCode = cols[0].trim();
    if (referenceCode.isEmpty()) {
      errors.add("Line " + lineNumber + ": missing reference code");
      return;
    }
    if (referenceCode.length() > MAX_REFERENCE_LENGTH) {
      errors.add("Line " + lineNumber + ": reference code exceeds 64 characters");
      return;
    }

    String amountText = cols[1].trim();
    if (amountText.length() > MAX_AMOUNT_TEXT_LENGTH
        || !PLAIN_DECIMAL.matcher(amountText).matches()) {
      errors.add("Line " + lineNumber + ": invalid amount");
      return;
    }

    BigDecimal amount = new BigDecimal(amountText);
    if (amount.compareTo(BigDecimal.ZERO) <= 0) {
      errors.add("Line " + lineNumber + ": amount must be positive");
      return;
    }
    if (amount.scale() > MAX_AMOUNT_SCALE || amount.precision() > MAX_AMOUNT_PRECISION) {
      errors.add("Line " + lineNumber + ": amount precision or scale exceeds limit");
      return;
    }

    String status = cols[2].trim().toUpperCase(Locale.ROOT);
    if (!ReconciliationService.FILE_STATUS_PAID.equals(status)
        && !ReconciliationService.FILE_STATUS_FAILED.equals(status)) {
      errors.add("Line " + lineNumber + ": invalid status");
      return;
    }

    records.add(new SettlementRecord(referenceCode, amount, status));
  }

  private static boolean isValidHeader(String headerLine) {
    String[] cols = headerLine.split(",", -1);
    return cols.length == 3
        && "reference_code".equalsIgnoreCase(cols[0].trim())
        && "amount".equalsIgnoreCase(cols[1].trim())
        && "status".equalsIgnoreCase(cols[2].trim());
  }
}
