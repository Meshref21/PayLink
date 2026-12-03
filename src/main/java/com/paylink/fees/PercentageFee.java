package com.paylink.fees;

import com.paylink.ConfigService;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;

@Service
public class PercentageFee implements FeeStrategy {

    private final ConfigService config;

    public PercentageFee(ConfigService config) {
        this.config = config;
    }

    @Override
    public FeeRuleType type() {
        return FeeRuleType.PERCENTAGE;
    }

    @Override
    public Money calculate(Money amount) {
        BigDecimal rate = FeeConfiguration.decimal(config, "fee.percentage.rate");
        if (rate.signum() < 0) {
            throw new IllegalStateException("Configuration key fee.percentage.rate must not be negative");
        }

        Money minimum = FeeConfiguration.money(config, "fee.percentage.min");
        return amount.multiply(rate).max(minimum);
    }
}
