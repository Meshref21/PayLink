package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.Customer;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SinglePaymentLimitRuleTest {

    private final ConfigService config = mock(ConfigService.class);
    private final SinglePaymentLimitRule rule = new SinglePaymentLimitRule(config);

    @Test
    void rejectsAmountsBelowTheMinimumWithAReadableReason() {
        configureLimits();

        assertThat(rule.check(payment("4.99")))
                .isEqualTo(FraudResult.reject(
                        "Payment amount 4.99 EGP is below minimum 5.00 EGP"));
    }

    @Test
    void acceptsTheMinimumBoundary() {
        configureLimits();

        assertThat(rule.check(payment("5.00"))).isEqualTo(FraudResult.pass());
    }

    @Test
    void acceptsTheMaximumBoundary() {
        configureLimits();

        assertThat(rule.check(payment("10000.00"))).isEqualTo(FraudResult.pass());
    }

    @Test
    void rejectsAmountsAboveTheMaximumWithAReadableReason() {
        configureLimits();

        assertThat(rule.check(payment("10000.01")))
                .isEqualTo(FraudResult.reject(
                        "Payment amount 10000.01 EGP exceeds maximum 10000.00 EGP"));
    }

    private void configureLimits() {
        when(config.getMoney("limit.payment.min"))
                .thenReturn(com.paylink.shared.money.Money.egp("5.00"));
        when(config.getMoney("limit.payment.max"))
                .thenReturn(com.paylink.shared.money.Money.egp("10000.00"));
    }

    private static Payment payment(String amount) {
        Payment payment = new Payment(PaymentStatus.INITIATED);
        payment.setCustomer(new Customer());
        payment.setAmount(new BigDecimal(amount));
        return payment;
    }
}