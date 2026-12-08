package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.payment.Payment;
import com.paylink.shared.money.Money;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(20)
public class SinglePaymentLimitRule implements FraudRule {

    private final ConfigService config;

    public SinglePaymentLimitRule(ConfigService config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "SinglePaymentLimit";
    }

    @Override
    public FraudResult check(Payment payment) {
        Money amount = payment.getAmountMoney();
        Money min = config.getMoney("limit.payment.min");
        Money max = config.getMoney("limit.payment.max");
        if (amount.isLessThan(min)) {
            return FraudResult.reject("Payment of " + FraudSupport.money(amount)
                    + " EGP is below the minimum of " + FraudSupport.money(min) + " EGP per payment");
        }
        if (amount.isGreaterThan(max)) {
            return FraudResult.reject("Payment of " + FraudSupport.money(amount)
                    + " EGP is above the maximum of " + FraudSupport.money(max) + " EGP per payment");
        }
        return FraudResult.pass();
    }
}