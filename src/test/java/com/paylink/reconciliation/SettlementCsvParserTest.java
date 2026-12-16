package com.paylink.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class SettlementCsvParserTest {

  private final SettlementCsvParser parser = new SettlementCsvParser();

  @Test
  void validFileReturnsAllRecords() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,100.00,PAID
        PAY-2,250.50,FAILED
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.errors()).isEmpty();
    assertThat(result.records())
        .containsExactly(
            new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"),
            new SettlementRecord("PAY-2", new BigDecimal("250.50"), "FAILED"));
  }

  @Test
  void wrongHeaderGivesNoRecordsAndOneError() throws IOException {
    String csv =
        """
        ref,total,state
        PAY-1,100.00,PAID
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 1");
  }

  @Test
  void blankReferenceRowIsSkippedWithLineNumber() throws IOException {
    String csv =
        """
        reference_code,amount,status
          ,100.00,PAID
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void nonNumericAmountRowIsSkippedWithLineNumber() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,100.00,PAID
        PAY-2,abc,PAID
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records())
        .containsExactly(new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"));
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 3");
  }

  @Test
  void negativeOrZeroAmountIsRejected() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,0.00,PAID
        PAY-2,-15.00,FAILED
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(2);
    assertThat(result.errors().get(0)).contains("Line 2");
    assertThat(result.errors().get(1)).contains("Line 3");
  }

  @Test
  void unknownStatusIsRejected() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,100.00,PENDING
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void statusIsTrimmedAndUpperCased() throws IOException {
    String csv =
        """
        reference_code,amount,status
         PAY-1 ,100.00,paid 
        PAY-2,50.00, failed
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.errors()).isEmpty();
    assertThat(result.records())
        .containsExactly(
            new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"),
            new SettlementRecord("PAY-2", new BigDecimal("50.00"), "FAILED"));
  }

  @Test
  void rowWithMissingColumnsIsRejected() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,100.00
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void emptyFileAndHeaderOnlyFileGiveNoRecordsAndNoCrash() throws IOException {
    SettlementCsvParser.ParseResult emptyResult = parser.parse(utf8(""));
    SettlementCsvParser.ParseResult headerOnlyResult =
        parser.parse(utf8("reference_code,amount,status\n"));

    assertThat(emptyResult.records()).isEmpty();
    assertThat(headerOnlyResult.records()).isEmpty();
    assertThat(headerOnlyResult.errors()).isEmpty();
  }

  @Test
  void blankLinesAreIgnored() throws IOException {
    String csv =
        """
        reference_code,amount,status

        PAY-1,100.00,PAID

        PAY-2,200.00,FAILED

        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.errors()).isEmpty();
    assertThat(result.records())
        .containsExactly(
            new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"),
            new SettlementRecord("PAY-2", new BigDecimal("200.00"), "FAILED"));
  }

  @Test
  void oneBadRowNeverStopsTheFile() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,100.00,PAID
        PAY-2,not-a-number,PAID
        PAY-3,300.00,FAILED
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records())
        .containsExactly(
            new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"),
            new SettlementRecord("PAY-3", new BigDecimal("300.00"), "FAILED"));
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 3");
  }

  @Test
  void amountKeepsScale() throws IOException {
    String csv =
        """
        reference_code,amount,status
        PAY-1,350.50,PAID
        """;

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.errors()).isEmpty();
    assertThat(result.records()).hasSize(1);
    BigDecimal amount = result.records().get(0).amount();
    assertThat(amount).isEqualByComparingTo("350.50");
    assertThat(amount.scale()).isEqualTo(2);
    assertThat(amount.toPlainString()).isEqualTo("350.50");
  }

  @Test
  void utf8BomAtStartIsHandled() throws IOException {
    String csv = "\uFEFFreference_code,amount,status\nPAY-1,100.00,PAID\n";

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.errors()).isEmpty();
    assertThat(result.records())
        .containsExactly(new SettlementRecord("PAY-1", new BigDecimal("100.00"), "PAID"));
  }

  @Test
  void longReferenceIsRejected() throws IOException {
    String longRef = "R".repeat(65);
    String csv = "reference_code,amount,status\n" + longRef + ",100.00,PAID\n";

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void scientificNotationAmountIsRejected() throws IOException {
    String csv = "reference_code,amount,status\nPAY-1,1e100000,PAID\n";

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void amountWithMoreThanTwoDecimalsIsRejected() throws IOException {
    String csv = "reference_code,amount,status\nPAY-1,10.123,PAID\n";

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void amountWithMoreThanTwelveDigitsPrecisionIsRejected() throws IOException {
    String csv = "reference_code,amount,status\nPAY-1,12345678901.23,PAID\n";

    SettlementCsvParser.ParseResult result = parser.parse(utf8(csv));

    assertThat(result.records()).isEmpty();
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).contains("Line 2");
  }

  @Test
  void moreThanFiftyThousandDataRowsStopsWithTooManyRowsError() throws IOException {
    StringBuilder sb = new StringBuilder("reference_code,amount,status\n");
    for (int i = 1; i <= 50_001; i++) {
      sb.append("PAY-").append(i).append(",10.00,PAID\n");
    }

    SettlementCsvParser.ParseResult result = parser.parse(utf8(sb.toString()));

    assertThat(result.records()).hasSize(50_000);
    assertThat(result.errors()).hasSize(1);
    assertThat(result.errors().get(0)).containsIgnoringCase("too many rows");
  }

  @Test
  void headerValidReflectsHeaderAndEmptyFile() throws IOException {
    SettlementCsvParser.ParseResult valid =
        parser.parse(utf8("reference_code,amount,status\nPAY-1,10.00,PAID\n"));
    SettlementCsvParser.ParseResult wrongHeader =
        parser.parse(utf8("ref,amt,st\nPAY-1,10.00,PAID\n"));
    SettlementCsvParser.ParseResult empty = parser.parse(utf8(""));

    assertThat(valid.headerValid()).isTrue();
    assertThat(wrongHeader.headerValid()).isFalse();
    assertThat(empty.headerValid()).isFalse();
  }

  private static ByteArrayInputStream utf8(String text) {
    return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
  }
}
