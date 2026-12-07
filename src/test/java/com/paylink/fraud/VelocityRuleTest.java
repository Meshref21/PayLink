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
import com.paylink.account.UserRepository;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VelocityRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private final ConfigService config = mock(ConfigService.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final Customer customer = new Customer();
    private final VelocityRule rule = new VelocityRule(
            config, payments, users, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        customer.setId(UUID.randomUUID());
        when(users.findById(customer.getId())).thenReturn(java.util.Optional.of(customer));
        when(config.getInt("velocity.max_payments")).thenReturn(5);
        when(config.getInt("velocity.window_seconds")).thenReturn(60);
        when(config.getInt("velocity.block_minutes")).thenReturn(10);
        when(payments.countCustomerPaymentsBetween(
                eq(customer.getId()), any(), any(), isNull())).thenReturn(0L);
    }

    @Test
    void allowsFivePriorPaymentsInsideTheSlidingWindow() {
        when(payments.countCustomerPaymentsBetween(
                eq(customer.getId()), any(), any(), isNull())).thenReturn(4L);

        assertThat(rule.check(payment())).isEqualTo(FraudResult.pass());
    }

    @Test
    void rejectsTheSixthPaymentAndPersistsATenMinuteBlock() {
        when(payments.countCustomerPaymentsBetween(
                eq(customer.getId()), any(), any(), isNull())).thenReturn(5L);

        assertThat(rule.check(payment())).isEqualTo(FraudResult.reject(
                "More than 5 payments in 60 seconds; account blocked for 10 minutes"));
        assertThat(customer.getBlockedUntil()).isEqualTo(NOW.plusSeconds(600));
        verify(users).save(customer);
    }

    @Test
    void queriesOnlyTheLastSixtySecondsAndExcludesTheCurrentPayment() {
        rule.check(payment());

        verify(payments).countCustomerPaymentsBetween(
                eq(customer.getId()),
                eq(NOW.minusSeconds(60)),
                eq(NOW),
                isNull());
    }

    @Test
    void doesNotCountPaymentsOlderThanTheSlidingWindow() {
        when(payments.countCustomerPaymentsBetween(
                eq(customer.getId()), any(), any(), isNull())).thenReturn(4L);

        assertThat(rule.check(payment())).isEqualTo(FraudResult.pass());
        verify(payments).countCustomerPaymentsBetween(
                eq(customer.getId()),
                eq(NOW.minusSeconds(60)),
                eq(NOW),
                isNull());
    }

    private Payment payment() {
        Payment payment = new Payment(PaymentStatus.INITIATED);
        payment.setCustomer(customer);
        return payment;
    }
}