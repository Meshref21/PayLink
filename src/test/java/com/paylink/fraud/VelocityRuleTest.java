package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.Customer;
import com.paylink.account.CustomerRepository;
import com.paylink.account.VerificationLevel;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VelocityRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Mock PaymentRepository payments;
    @Mock CustomerRepository customers;
    @Mock ConfigService config;

    VelocityRule rule;
    Customer customer;
    Payment payment;

    @BeforeEach
    void setUp() {
        // lenient: the non-customer test returns before reading any config
        lenient().when(config.getInt("velocity.max_payments")).thenReturn(5);
        lenient().when(config.getInt("velocity.window_seconds")).thenReturn(60);
        lenient().when(config.getInt("velocity.block_minutes")).thenReturn(10);

        customer = FraudFixtures.customer(VerificationLevel.BASIC);
        payment = FraudFixtures.payment(customer, "100.00");

        rule = new VelocityRule(payments, customers, config, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void earlierPaymentsInWindow(long count) {
        when(payments.countCustomerPaymentsSince(
                eq(customer.getId()), eq(NOW.minusSeconds(60)), eq(payment.getId())))
                .thenReturn(count);
    }

    @Test
    void firstFivePaymentsPass() {
        for (long earlier = 0; earlier <= 4; earlier++) {
            earlierPaymentsInWindow(earlier);
            assertThat(rule.check(payment).passed()).as("payment #%d", earlier + 1).isTrue();
        }
        verify(customers, never()).save(customer);
        assertThat(customer.getBlockedUntil()).isNull();
    }

    @Test
    void sixthPaymentInTheWindowIsRejectedWithMessage() {
        earlierPaymentsInWindow(5);

        FraudResult result = rule.check(payment);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(
                "Too many payments: more than 5 in 60 seconds. Account blocked for 10 minutes");
    }

    @Test
    void sixthPaymentBlocksTheAccountForTenMinutes() {
        earlierPaymentsInWindow(5);

        rule.check(payment);

        assertThat(customer.getBlockedUntil()).isEqualTo(NOW.plusSeconds(600));
        verify(customers).save(customer);
    }

    @Test
    void windowIsTheLastSixtySecondsFromNow() {
        earlierPaymentsInWindow(0);

        rule.check(payment);

        // payments older than now-60s are not counted: that is the 'since' passed to the query
        verify(payments).countCustomerPaymentsSince(
                customer.getId(), NOW.minusSeconds(60), payment.getId());
    }

    @Test
    void nonCustomerPayerIsNotRateLimited() {
        Payment agentPayment = FraudFixtures.payment(FraudFixtures.nonCustomer(), "100.00");

        assertThat(rule.check(agentPayment).passed()).isTrue();
        verify(payments, never()).countCustomerPaymentsSince(any(), any(), any());
    }
}