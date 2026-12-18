package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.wallet.LedgerEntry;
import com.paylink.wallet.LedgerEntryRepository;
import com.paylink.wallet.LedgerEntryType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** FR-28: daily totals per biller — payments, fees earned, commissions, failures. */
@ExtendWith(MockitoExtension.class)
class DailyReportServiceTest {

  @Mock private PaymentRepository payments;
  @Mock private LedgerEntryRepository ledgerEntries;
  @Mock private BillerRepository billers;

  @InjectMocks private DailyReportService service;

  private Biller electroCo;
  private Instant from;
  private Instant to;

  @BeforeEach
  void setUp() {
    electroCo = new Biller("ElectroCo", "ELECTROCO");
    LocalDate day = LocalDate.of(2026, 12, 17);
    from = day.atStartOfDay(ZoneOffset.UTC).toInstant();
    to = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
  }

  private Payment payment(PaymentStatus status, Biller biller, String fee, Instant createdAt) {
    Payment payment = new Payment(status);
    payment.setBiller(biller);
    payment.setFeeAmount(new BigDecimal(fee));
    payment.setCreatedAt(createdAt);
    return payment;
  }

  private LedgerEntry commission(String amount, UUID paymentId, Instant createdAt) {
    LedgerEntry entry = new LedgerEntry();
    entry.setEntryType(LedgerEntryType.COMMISSION);
    entry.setAmount(new BigDecimal(amount));
    entry.setPaymentId(paymentId);
    entry.setCreatedAt(createdAt);
    return entry;
  }

  @Test
  void aggregatesPaymentsFeesCommissionsAndFailuresPerBiller() {
    Instant morning = Instant.parse("2026-12-17T09:00:00Z");
    Instant noon = Instant.parse("2026-12-17T12:00:00Z");
    Payment completed = payment(PaymentStatus.COMPLETED, electroCo, "2.50", morning);
    Payment failed = payment(PaymentStatus.FAILED, electroCo, "2.50", noon);
    when(payments.findByCreatedAtBetweenOrderByCreatedAtAsc(from, to))
        .thenReturn(List.of(completed, failed));

    UUID commissionPaymentId = UUID.randomUUID();
    when(ledgerEntries.findByEntryTypeAndCreatedAtBetweenOrderByCreatedAtAsc(
        LedgerEntryType.COMMISSION, from, to))
        .thenReturn(List.of(commission("1.00", commissionPaymentId, noon)));
    when(payments.findById(commissionPaymentId)).thenReturn(Optional.of(completed));
    when(billers.findById(electroCo.getId())).thenReturn(Optional.of(electroCo));

    DailyReportService.DailyReportResponse report = service.dailyReport(LocalDate.of(2026, 12, 17));

    assertThat(report.date()).isEqualTo(LocalDate.of(2026, 12, 17));
    assertThat(report.rows()).hasSize(1);
    DailyReportService.DailyReportRow row = report.rows().get(0);
    assertThat(row.billerName()).isEqualTo("ElectroCo");
    assertThat(row.paymentCount()).isEqualTo(2);
    assertThat(row.feesEarned()).isEqualByComparingTo("2.50"); // fee only on COMPLETED
    assertThat(row.commissionsPaid()).isEqualByComparingTo("1.00");
    assertThat(row.failedCount()).isEqualTo(1);
  }

  @Test
  void orphanCommissionEntriesAreIgnored() {
    // A COMMISSION ledger entry whose payment cannot be resolved cannot be attributed
    // to a biller, so it is skipped rather than inventing a row.
    UUID orphanPaymentId = UUID.randomUUID();
    when(payments.findByCreatedAtBetweenOrderByCreatedAtAsc(from, to)).thenReturn(List.of());
    when(ledgerEntries.findByEntryTypeAndCreatedAtBetweenOrderByCreatedAtAsc(
        LedgerEntryType.COMMISSION, from, to))
        .thenReturn(List.of(commission("0.50", orphanPaymentId, from)));
    when(payments.findById(orphanPaymentId)).thenReturn(Optional.empty());

    DailyReportService.DailyReportResponse report = service.dailyReport(LocalDate.of(2026, 12, 17));

    assertThat(report.rows()).isEmpty();
  }
}
