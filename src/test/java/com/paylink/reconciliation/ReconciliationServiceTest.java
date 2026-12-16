package com.paylink.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.payment.Payment;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReconciliationServiceTest {

  private final ReconciliationService service = new ReconciliationService();

  @Test
  void noDifferences() {
    List<Payment> paylink = List.of(payment("A1", PaymentStatus.COMPLETED, "350.00"));
    List<SettlementRecord> file = List.of(record("A1", "350.00", "PAID"));

    assertThat(service.compare(paylink, file)).isEmpty();
  }

  @Test
  void amountMismatch() {
    List<Payment> paylink = List.of(payment("A1", PaymentStatus.COMPLETED, "100.00"));
    List<SettlementRecord> file = List.of(record("A1", "120.00", "PAID"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).referenceCode()).isEqualTo("A1");
    assertThat(result.get(0).kind()).isEqualTo(DiscrepancyKind.AMOUNT_MISMATCH);
  }

  @Test
  void amountDifferentScaleIsNotMismatch() {
    List<Payment> paylink = List.of(payment("A1", PaymentStatus.COMPLETED, "350.0"));
    List<SettlementRecord> file = List.of(record("A1", "350.00", "PAID"));

    assertThat(service.compare(paylink, file)).isEmpty();
  }

  @Test
  void amountAndStatusBothDiffer() {
    List<Payment> paylink = List.of(payment("A1", PaymentStatus.COMPLETED, "350.00"));
    List<SettlementRecord> file = List.of(record("A1", "320.00", "FAILED"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).referenceCode()).isEqualTo("A1");
    assertThat(result.get(0).kind()).isEqualTo(DiscrepancyKind.AMOUNT_MISMATCH);
  }

  @Test
  void amountMismatchValuesShowStatusAndAmount() {
    List<Payment> paylink = List.of(payment("A1", PaymentStatus.COMPLETED, "350.00"));
    List<SettlementRecord> file = List.of(record("A1", "320.00", "PAID"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result)
        .containsExactly(
            new Discrepancy(
                "A1", DiscrepancyKind.AMOUNT_MISMATCH, "COMPLETED 350.00", "PAID 320.00"));
  }

  @Test
  void missingOnBiller() {
    List<Payment> paylink =
        List.of(
            payment("C1", PaymentStatus.COMPLETED, "100.00"),
            payment("S1", PaymentStatus.SENT_TO_BILLER, "200.00"),
            payment("U1", PaymentStatus.UNKNOWN, "300.00"));

    List<Discrepancy> result = service.compare(paylink, List.of());

    assertThat(result)
        .extracting(Discrepancy::referenceCode, Discrepancy::kind)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple("C1", DiscrepancyKind.MISSING_ON_BILLER),
            org.assertj.core.groups.Tuple.tuple("S1", DiscrepancyKind.MISSING_ON_BILLER),
            org.assertj.core.groups.Tuple.tuple("U1", DiscrepancyKind.MISSING_ON_BILLER));
  }

  @Test
  void failedOrRefundedAbsentFromFileIsNotReported() {
    List<Payment> paylink =
        List.of(
            payment("F1", PaymentStatus.FAILED, "100.00"),
            payment("R1", PaymentStatus.REFUNDED, "200.00"));

    assertThat(service.compare(paylink, List.of())).isEmpty();
  }

  @Test
  void missingOnPaylink() {
    List<SettlementRecord> file =
        List.of(record("P1", "100.00", "PAID"), record("P2", "50.00", "FAILED"));

    List<Discrepancy> result = service.compare(List.of(), file);

    assertThat(result)
        .extracting(Discrepancy::referenceCode, Discrepancy::kind)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple("P1", DiscrepancyKind.MISSING_ON_PAYLINK),
            org.assertj.core.groups.Tuple.tuple("P2", DiscrepancyKind.MISSING_ON_PAYLINK));
  }

  @Test
  void statusMismatch() {
    List<Payment> paylink = List.of(payment("A1", PaymentStatus.COMPLETED, "200.00"));
    List<SettlementRecord> file = List.of(record("A1", "200.00", "FAILED"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).kind()).isEqualTo(DiscrepancyKind.STATUS_MISMATCH);
  }

  @Test
  void hardCase7() {
    List<Payment> paylink = List.of(payment("A2", PaymentStatus.FAILED, "200.00"));
    List<SettlementRecord> file = List.of(record("A2", "200.00", "PAID"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).referenceCode()).isEqualTo("A2");
    assertThat(result.get(0).kind()).isEqualTo(DiscrepancyKind.STATUS_MISMATCH);
  }

  @Test
  void refundedVsPaid() {
    List<Payment> paylink = List.of(payment("A3", PaymentStatus.REFUNDED, "200.00"));
    List<SettlementRecord> file = List.of(record("A3", "200.00", "PAID"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).kind()).isEqualTo(DiscrepancyKind.STATUS_MISMATCH);
  }

  @Test
  void failedVsFileFailed() {
    List<Payment> paylink = List.of(payment("F1", PaymentStatus.FAILED, "150.00"));
    List<SettlementRecord> file = List.of(record("F1", "150.00", "FAILED"));

    assertThat(service.compare(paylink, file)).isEmpty();
  }

  @Test
  void refundedVsFileFailed() {
    List<Payment> paylink = List.of(payment("R1", PaymentStatus.REFUNDED, "150.00"));
    List<SettlementRecord> file = List.of(record("R1", "150.00", "FAILED"));

    assertThat(service.compare(paylink, file)).isEmpty();
  }

  @Test
  void unknownVsPaid() {
    List<Payment> paylink = List.of(payment("U1", PaymentStatus.UNKNOWN, "200.00"));
    List<SettlementRecord> file = List.of(record("U1", "200.00", "PAID"));

    assertThat(service.compare(paylink, file)).isEmpty();
  }

  @Test
  void unknownVsFileFailed() {
    List<Payment> paylink = List.of(payment("U1", PaymentStatus.UNKNOWN, "200.00"));
    List<SettlementRecord> file = List.of(record("U1", "200.00", "FAILED"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).kind()).isEqualTo(DiscrepancyKind.STATUS_MISMATCH);
  }

  @Test
  void initiatedFundsHeldRejectedAreNeverReported() {
    List<Payment> paylink =
        List.of(
            payment("I1", PaymentStatus.INITIATED, "100.00"),
            payment("H1", PaymentStatus.FUNDS_HELD, "100.00"),
            payment("J1", PaymentStatus.REJECTED, "100.00"));
    List<SettlementRecord> file = List.of(record("I1", "100.00", "PAID"));

    assertThat(service.compare(paylink, file)).isEmpty();
  }

  @Test
  void duplicateReferenceInFileKeepsFirst() {
    List<Payment> paylink =
        List.of(
            payment("D1", PaymentStatus.COMPLETED, "100.00"),
            payment("D2", PaymentStatus.COMPLETED, "100.00"));
    List<SettlementRecord> file =
        List.of(
            record("D1", "100.00", "PAID"),
            record("D1", "999.00", "PAID"),
            record("D2", "200.00", "PAID"),
            record("D2", "100.00", "PAID"));

    List<Discrepancy> result = service.compare(paylink, file);

    assertThat(result)
        .containsExactly(
            new Discrepancy(
                "D2", DiscrepancyKind.AMOUNT_MISMATCH, "COMPLETED 100.00", "PAID 200.00"));
  }

  private static Payment payment(String referenceCode, PaymentStatus status, String amount) {
    Payment payment = new Payment(status);
    payment.setReferenceCode(referenceCode);
    payment.setAmount(new BigDecimal(amount));
    return payment;
  }

  private static SettlementRecord record(String referenceCode, String amount, String status) {
    return new SettlementRecord(referenceCode, new BigDecimal(amount), status);
  }
}
