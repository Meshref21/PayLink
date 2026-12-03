package com.paylink.fees;

import com.paylink.ConfigService;
import com.paylink.shared.money.Money;
import org.springframework.stereotype.Service;

@Service
public class FixedFee implements FeeStrategy {

    private final ConfigService config;

    public FixedFee(ConfigService config) {
        this.config = config;
    }

    @Override
    public FeeRuleType type() {
        return FeeRuleType.FIXED;
    }

    @Override
    public Money calculate(Money amount) {
        return FeeConfiguration.money(config, "fee.fixed.amount");
    }
}
