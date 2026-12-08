package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.VerificationLevel;
import com.paylink.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SinglePaymentLimitRuleTest {

    @Mock ConfigService config;
    SinglePaymentLimitRule rule;

    @BeforeEach
    void setUp() {
        when(config.getMoney("limit.payment.min")).thenReturn(Money.egp("5.00"));
        when(config.getMoney("limit.payment.max")).thenReturn(Money.egp("10000.00"));
        rule = new SinglePaymentLimitRule(config);
    }

    private FraudResult check(String amount) {
        return rule.check(FraudFixtures.payment(
                FraudFixtures.customer(VerificationLevel.BASIC), amount));
    }

    @ParameterizedTest
    @CsvSource({"4.99,false", "5.00,true", "5.01,true", "10000.00,true", "10000.01,false"})
    void boundaries(String amount, boolean shouldPass) {
        assertThat(check(amount).passed()).isEqualTo(shouldPass);
    }

    @Test
    void belowMinimumMessage() {
        assertThat(check("4.99").reason())
                .isEqualTo("Payment of 4.99 EGP is below the minimum of 5.00 EGP per payment");
    }

    @Test
    void aboveMaximumMessage() {
        assertThat(check("10000.01").reason())
                .isEqualTo("Payment of 10,000.01 EGP is above the maximum of 10,000.00 EGP per payment");
    }
}