package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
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
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DailyLimitRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-06T22:00:00Z");

    private final ConfigService config = mock(ConfigService.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final DailyLimitRule rule = new DailyLimitRule(
            config, payments, Clock.fixed(NOW, ZoneId.of("UTC")));
    private final Customer customer = new Customer();

    @BeforeEach
    void setUp() {
        customer.setId(UUID.randomUUID());
        customer.setVerificationLevel(VerificationLevel.BASIC);
        when(config.get("fraud.time_zone")).thenReturn("Africa/Cairo");
        when(config.getMoney("limit.daily.basic")).thenReturn(Money.egp("5000.00"));
        when(config.getMoney("limit.daily.verified")).thenReturn(Money.egp("30000.00"));
        when(payments.sumCustomerAmountBetween(
                eq(customer.getId()), any(), any(), isNull(), any()))
                .thenReturn(BigDecimal.ZERO);
    }

    @Test
    void rejectsBasicAccountWhenNewPaymentExceedsItsDailyLimit() {
        when(payments.sumCustomerAmountBetween(
                eq(customer.getId()), any(), any(), isNull(), any()))
                .thenReturn(new BigDecimal("4800.00"));

        assertThat(rule.check(payment("201.00")))
                .isEqualTo(FraudResult.reject(
                        "Daily limit of 5,000.00 EGP exceeded for a basic account "
                                + "(already paid 4,800.00 today)"));
    }

    @Test
    void usesTheVerifiedAccountLimit() {
        customer.setVerificationLevel(VerificationLevel.VERIFIED);
        when(payments.sumCustomerAmountBetween(
                eq(customer.getId()), any(), any(), isNull(), any()))
                .thenReturn(new BigDecimal("29900.00"));

        assertThat(rule.check(payment("101.00")))
                .isEqualTo(FraudResult.reject(
                        "Daily limit of 30,000.00 EGP exceeded for a verified account "
                                + "(already paid 29,900.00 today)"));
    }

    @Test
    void acceptsExactlyTheBasicDailyLimit() {
        when(payments.sumCustomerAmountBetween(
                eq(customer.getId()), any(), any(), isNull(), any()))
                .thenReturn(new BigDecimal("4900.00"));

        assertThat(rule.check(payment("100.00"))).isEqualTo(FraudResult.pass());
    }

    @Test
    void startsTheWindowAtCairoMidnightUsingTheInjectedClock() {
        rule.check(payment("100.00"));

        verify(payments).sumCustomerAmountBetween(
                eq(customer.getId()),
                eq(Instant.parse("2026-12-06T22:00:00Z")),
                eq(Instant.parse("2026-12-07T22:00:00Z")),
                isNull(),
                eq(List.of(PaymentStatus.REJECTED, PaymentStatus.FAILED)));
    }

    @Test
    void excludesRejectedAndFailedPaymentsFromTheDailyTotal() {
        rule.check(payment("100.00"));

        verify(payments).sumCustomerAmountBetween(
                eq(customer.getId()), any(), any(), isNull(),
                eq(List.of(PaymentStatus.REJECTED, PaymentStatus.FAILED)));
    }

    private Payment payment(String amount) {
        Payment payment = new Payment(PaymentStatus.INITIATED);
        payment.setCustomer(customer);
        payment.setAmount(new BigDecimal(amount));
        return payment;
    }
}