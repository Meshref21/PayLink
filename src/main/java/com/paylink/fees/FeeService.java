package com.paylink.fees;

import com.paylink.shared.money.Money;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class FeeService {

    private final FeeRuleRepository rules;
    private final Map<FeeRuleType, FeeStrategy> strategies;

    public FeeService(FeeRuleRepository rules, List<FeeStrategy> strategies) {
        this.rules = rules;
        this.strategies = new EnumMap<>(FeeRuleType.class);
        for (FeeStrategy strategy : strategies) {
            FeeStrategy previous = this.strategies.put(strategy.type(), strategy);
            if (previous != null) {
                throw new IllegalArgumentException(
                        "Multiple fee strategies configured for " + strategy.type());
            }
        }
    }

    public Money feeFor(UUID serviceId, Money amount) {
        FeeRule rule = rules.findByServiceId(serviceId)
                .orElseThrow(() -> new IllegalStateException(
                        "No fee rule configured for service " + serviceId));
        FeeStrategy strategy = strategies.get(rule.getRuleType());
        if (strategy == null) {
            throw new IllegalStateException(
                    "No fee strategy configured for rule type " + rule.getRuleType());
        }
        return strategy.calculate(amount);
    }

    public Money totalFor(UUID serviceId, Money amount) {
        return amount.add(feeFor(serviceId, amount));
    }
}
