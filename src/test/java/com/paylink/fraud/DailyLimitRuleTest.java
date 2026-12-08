package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.Customer;
import com.paylink.account.VerificationLevel;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DailyLimitRuleTest {

    // 12:00 in Cairo (UTC+2 in December); Cairo midnight = 22:00Z the day before
    private static final Instant NOON_CAIRO = Instant.parse("2026-12-07T10:00:00Z");
    private static final Instant CAIRO_MIDNIGHT = Instant.parse("2026-12-06T22:00:00Z");

    @Mock PaymentRepository payments;
    @Mock ConfigService config;

    @BeforeEach
    void setUp() {
        // lenient: a BASIC test never reads the VERIFIED limit, and vice versa
        lenient().when(config.getMoney("limit.daily.basic")).thenReturn(Money.egp("5000.00"));
        lenient().when(config.getMoney("limit.daily.verified")).thenReturn(Money.egp("30000.00"));
        lenient().when(config.get("limit.daily.zone")).thenReturn("Africa/Cairo");
    }

    private DailyLimitRule ruleAt(Instant now) {
        return new DailyLimitRule(payments, config, Clock.fixed(now, ZoneOffset.UTC));
    }

    private void alreadyPaid(Payment p, Instant since, String amount) {
        when(payments.sumCustomerAmountSinceExcluding(
                eq(p.getCustomer().getId()), eq(since), eq(p.getId()), any()))
                .thenReturn(new BigDecimal(amount));
    }

    private Payment payment(VerificationLevel level, String amount) {
        return FraudFixtures.payment(FraudFixtures.customer(level), amount);
    }

    @Test
    void basicPassesExactlyAtTheLimit() {
        Payment p = payment(VerificationLevel.BASIC, "200.00");
        alreadyPaid(p, CAIRO_MIDNIGHT, "4800.00");

        assertThat(ruleAt(NOON_CAIRO).check(p).passed()).isTrue();
    }

    @Test
    void basicRejectedOneCentOverTheLimitWithMessage() {
        Payment p = payment(VerificationLevel.BASIC, "200.01");
        alreadyPaid(p, CAIRO_MIDNIGHT, "4800.00");

        FraudResult result = ruleAt(NOON_CAIRO).check(p);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(
                "Daily limit of 5,000.00 EGP exceeded for a basic account"
                        + " (already paid 4,800.00 today)");
    }

    @Test
    void verifiedUsesTheHigherLimit() {
        Payment ok = payment(VerificationLevel.VERIFIED, "1000.00");
        alreadyPaid(ok, CAIRO_MIDNIGHT, "29000.00");
        assertThat(ruleAt(NOON_CAIRO).check(ok).passed()).isTrue();

        Payment tooMuch = payment(VerificationLevel.VERIFIED, "1000.01");
        alreadyPaid(tooMuch, CAIRO_MIDNIGHT, "29000.00");
        FraudResult result = ruleAt(NOON_CAIRO).check(tooMuch);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(
                "Daily limit of 30,000.00 EGP exceeded for a verified account"
                        + " (already paid 29,000.00 today)");
    }

    @Test
    void dayResetsAtCairoMidnight() {
        Payment p = payment(VerificationLevel.BASIC, "500.00");
        Instant lastSecondOfDay = Instant.parse("2026-12-06T21:59:59Z");     // 23:59:59 Cairo
        Instant firstSecondOfNewDay = Instant.parse("2026-12-06T22:00:00Z"); // 00:00:00 Cairo

        alreadyPaid(p, Instant.parse("2026-12-05T22:00:00Z"), "4900.00"); // previous day's window
        alreadyPaid(p, firstSecondOfNewDay, "0.00");                      // new day's window

        assertThat(ruleAt(lastSecondOfDay).check(p).passed()).isFalse();
        assertThat(ruleAt(firstSecondOfNewDay).check(p).passed()).isTrue();
    }

    @Test
    void rejectedFailedAndRefundedPaymentsAreNotCounted() {
        Payment p = payment(VerificationLevel.BASIC, "100.00");
        alreadyPaid(p, CAIRO_MIDNIGHT, "0.00");

        ruleAt(NOON_CAIRO).check(p);

        verify(payments).sumCustomerAmountSinceExcluding(
                eq(p.getCustomer().getId()), eq(CAIRO_MIDNIGHT), eq(p.getId()),
                argThat(s -> Set.copyOf(s).equals(
                        Set.of(PaymentStatus.REJECTED, PaymentStatus.FAILED,
                                PaymentStatus.REFUNDED))));
    }

    @Test
    void customerOverrideReplacesTheLevelLimit() {
        Customer c = FraudFixtures.customer(VerificationLevel.BASIC);
        c.setDailyLimitOverride(new BigDecimal("7000.00"));
        Payment p = FraudFixtures.payment(c, "200.01");
        alreadyPaid(p, CAIRO_MIDNIGHT, "6800.00");

        FraudResult result = ruleAt(NOON_CAIRO).check(p);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(
                "Daily limit of 7,000.00 EGP exceeded for this account"
                        + " (already paid 6,800.00 today)");
    }

    @Test
    void nonCustomerPayerUsesTheLevelLimit() {
        var agent = FraudFixtures.nonCustomer();
        Payment p = FraudFixtures.payment(agent, "200.00");
        alreadyPaid(p, CAIRO_MIDNIGHT, "4800.00");

        assertThat(ruleAt(NOON_CAIRO).check(p).passed()).isTrue();
    }
}