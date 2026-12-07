package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.payment.Payment;
import com.paylink.shared.money.Money;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(2)
public class SinglePaymentLimitRule implements FraudRule {

    private final ConfigService config;

    public SinglePaymentLimitRule(ConfigService config) {
        this.config = config;
    }

    @Override
    public FraudResult check(Payment payment) {
        Money amount = payment.getAmountMoney();
        Money minimum = config.getMoney("limit.payment.min");
        Money maximum = config.getMoney("limit.payment.max");
        if (amount.isLessThan(minimum)) {
            return FraudResult.reject(
                    "Payment amount " + amount + " is below minimum " + minimum);
        }
        if (amount.isGreaterThan(maximum)) {
            return FraudResult.reject(
                    "Payment amount " + amount + " exceeds maximum " + maximum);
        }
        return FraudResult.pass();
    }
}