package com.paylink.reconciliation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.paylink.audit.AuditRecorder;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.exceptions.CatalogNotFoundException;
import com.paylink.exceptions.DuplicateSettlementReportException;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceReconcileTest {

  private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
  private static final LocalDate SETTLEMENT_DATE = LocalDate.of(2026, 6, 15);
  private static final String ACTOR = "admin:11111111-1111-1111-1111-111111111111";

  @Mock private PaymentRepository payments;
  @Mock private SettlementReportRepository reports;
  @Mock private BillerRepository billers;
  @Mock private AuditRecorder auditRecorder;

  @Captor private ArgumentCaptor<Instant> fromCaptor;
  @Captor private ArgumentCaptor<Instant> toCaptor;
  @Captor private ArgumentCaptor<Collection<PaymentStatus>> excludedCaptor;
  @Captor private ArgumentCaptor<SettlementReport> reportCaptor;

  private ReconciliationService service;
  private Biller biller;
  private UUID billerId;

  @BeforeEach
  void setUp() {
    service = new ReconciliationService(payments, reports, billers, auditRecorder);
    biller = new Biller("ElectroCo", "ELECTROCO");
    billerId = biller.getId();
  }

  @Test
  void unknownBillerThrowsNotFound() {
    when(billers.findById(billerId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.reconcile(billerId, SETTLEMENT_DATE, List.of(), ACTOR))
        .isInstanceOf(CatalogNotFoundException.class);

    verify(reports, never()).save(any());
    verifyNoInteractions(auditRecorder);
  }

  @Test
  void existingReportForSameBillerAndDateThrowsDuplicate() {
    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(true);

    assertThatThrownBy(() -> service.reconcile(billerId, SETTLEMENT_DATE, List.of(), ACTOR))
        .isInstanceOf(DuplicateSettlementReportException.class);

    verify(reports, never()).save(any());
    verifyNoInteractions(payments, auditRecorder);
  }

  @Test
  void queryUsesCairoDayWindow() {
    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(false);
    when(payments.findForReconciliation(eq(billerId), any(), any(), anyCollection()))
        .thenReturn(List.of());
    stubSaveAssigningId(UUID.randomUUID());

    service.reconcile(billerId, SETTLEMENT_DATE, List.of(), ACTOR);

    verify(payments)
        .findForReconciliation(
            eq(billerId), fromCaptor.capture(), toCaptor.capture(), excludedCaptor.capture());
    assertThat(fromCaptor.getValue()).isEqualTo(SETTLEMENT_DATE.atStartOfDay(CAIRO).toInstant());
    assertThat(toCaptor.getValue())
        .isEqualTo(SETTLEMENT_DATE.plusDays(1).atStartOfDay(CAIRO).toInstant());
    assertThat(excludedCaptor.getValue())
        .containsExactlyInAnyOrder(
            PaymentStatus.INITIATED, PaymentStatus.FUNDS_HELD, PaymentStatus.REJECTED);
  }

  @Test
  void savesReportWithCountsAndDiscrepancies() {
    Payment matched = payment("P1", PaymentStatus.COMPLETED, "100.00");
    Payment hardCase7 = payment("P2", PaymentStatus.FAILED, "200.00");
    List<SettlementRecord> file =
        List.of(
            new SettlementRecord("P1", new BigDecimal("100.00"), "PAID"),
            new SettlementRecord("P2", new BigDecimal("200.00"), "PAID"));

    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(false);
    when(payments.findForReconciliation(eq(billerId), any(), any(), anyCollection()))
        .thenReturn(List.of(matched, hardCase7));
    stubSaveAssigningId(UUID.randomUUID());

    service.reconcile(billerId, SETTLEMENT_DATE, file, ACTOR);

    verify(reports).save(reportCaptor.capture());
    SettlementReport saved = reportCaptor.getValue();
    assertThat(saved.getBiller()).isSameAs(biller);
    assertThat(saved.getSettlementDate()).isEqualTo(SETTLEMENT_DATE);
    assertThat(saved.getPaylinkCount()).isEqualTo(2);
    assertThat(saved.getSettlementCount()).isEqualTo(2);
    assertThat(saved.getDiscrepancyCount()).isEqualTo(1);
    assertThat(saved.getDiscrepancies()).hasSize(1);
    SettlementDiscrepancy discrepancy = saved.getDiscrepancies().get(0);
    assertThat(discrepancy.getReferenceCode()).isEqualTo("P2");
    assertThat(discrepancy.getKind()).isEqualTo(DiscrepancyKind.STATUS_MISMATCH);
    assertThat(discrepancy.getPaylinkValue()).isEqualTo("FAILED 200.00");
    assertThat(discrepancy.getSettlementValue()).isEqualTo("PAID 200.00");
    assertThat(discrepancy.getReport()).isSameAs(saved);
  }

  @Test
  void writesAuditRow() {
    UUID reportId = UUID.randomUUID();
    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(false);
    when(payments.findForReconciliation(eq(billerId), any(), any(), anyCollection()))
        .thenReturn(List.of());
    stubSaveAssigningId(reportId);

    service.reconcile(billerId, SETTLEMENT_DATE, List.of(), ACTOR);

    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("RECONCILIATION_GENERATED"),
            anyString(),
            eq("SettlementReport"),
            eq(reportId.toString()));
  }

  @Test
  void neverSavesOrModifiesAPayment() {
    Payment p = payment("P1", PaymentStatus.UNKNOWN, "150.00");
    List<SettlementRecord> file =
        List.of(new SettlementRecord("P1", new BigDecimal("150.00"), "PAID"));

    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(false);
    when(payments.findForReconciliation(eq(billerId), any(), any(), anyCollection()))
        .thenReturn(List.of(p));
    stubSaveAssigningId(UUID.randomUUID());

    service.reconcile(billerId, SETTLEMENT_DATE, file, ACTOR);

    verify(payments, never()).save(any());
    verify(payments, never()).saveAndFlush(any());
    verify(payments, never()).saveAll(any());
    assertThat(p.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
  }

  @Test
  void dataIntegrityViolationOnSaveBecomesDuplicate() {
    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(false);
    when(payments.findForReconciliation(eq(billerId), any(), any(), anyCollection()))
        .thenReturn(List.of());
    ConstraintViolationException uniqueViolation =
        new ConstraintViolationException(
            "duplicate key",
            new SQLException("duplicate key value violates unique constraint", "23505"),
            "settlement_reports_biller_id_settlement_date_key");
    when(reports.save(any(SettlementReport.class)))
        .thenThrow(new DataIntegrityViolationException("duplicate key", uniqueViolation));

    assertThatThrownBy(() -> service.reconcile(billerId, SETTLEMENT_DATE, List.of(), ACTOR))
        .isInstanceOf(DuplicateSettlementReportException.class);

    verifyNoInteractions(auditRecorder);
  }

  @Test
  void nonUniqueDataIntegrityViolationIsRethrown() {
    when(billers.findById(billerId)).thenReturn(Optional.of(biller));
    when(reports.existsByBillerIdAndSettlementDate(billerId, SETTLEMENT_DATE)).thenReturn(false);
    when(payments.findForReconciliation(eq(billerId), any(), any(), anyCollection()))
        .thenReturn(List.of());
    when(reports.save(any(SettlementReport.class)))
        .thenThrow(
            new DataIntegrityViolationException(
                "value too long", new SQLException("value too long for type", "22001")));

    assertThatThrownBy(() -> service.reconcile(billerId, SETTLEMENT_DATE, List.of(), ACTOR))
        .isInstanceOf(DataIntegrityViolationException.class);

    verifyNoInteractions(auditRecorder);
  }

  private void stubSaveAssigningId(UUID id) {
    when(reports.save(any(SettlementReport.class)))
        .thenAnswer(
            inv -> {
              SettlementReport report = inv.getArgument(0);
              report.setId(id);
              return report;
            });
  }

  private static Payment payment(String referenceCode, PaymentStatus status, String amount) {
    Payment payment = new Payment(status);
    payment.setReferenceCode(referenceCode);
    payment.setAmount(new BigDecimal(amount));
    return payment;
  }
}
