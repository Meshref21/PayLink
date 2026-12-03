package com.paylink.fees;

import com.paylink.ConfigService;
import com.paylink.shared.money.Money;
import org.springframework.stereotype.Service;

@Service
public class TieredFee implements FeeStrategy {

    private final ConfigService config;

    public TieredFee(ConfigService config) {
        this.config = config;
    }

    @Override
    public FeeRuleType type() {
        return FeeRuleType.TIERED;
    }

    @Override
    public Money calculate(Money amount) {
        Money threshold = FeeConfiguration.money(config, "fee.tiered.threshold");
        Money lowFee = FeeConfiguration.money(config, "fee.tiered.low");
        Money highFee = FeeConfiguration.money(config, "fee.tiered.high");
        return amount.isGreaterThan(threshold) ? highFee : lowFee;
    }
}
