package com.paylink.fees;

import com.paylink.catalog.BillerService;
import com.paylink.shared.money.Money;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Calculates service fees and totals, applying the active zero-fee promotion when eligible. */
@Service
@Transactional(readOnly = true)
public class FeeService {

    private final FeeRuleRepository rules;
    private final Map<FeeRuleType, FeeStrategy> strategies;
    private final PromotionPolicy promotion;

    /** Creates a fee service backed by rule lookup, fee strategies, and promotion policy. */
    public FeeService(
            FeeRuleRepository rules,
            List<FeeStrategy> strategies,
            PromotionPolicy promotion) {
        this.rules = rules;
        this.promotion = promotion;
        this.strategies = new EnumMap<>(FeeRuleType.class);
        for (FeeStrategy strategy : strategies) {
            FeeStrategy previous = this.strategies.put(strategy.type(), strategy);
            if (previous != null) {
                throw new IllegalArgumentException(
                        "Multiple fee strategies configured for " + strategy.type());
            }
        }
    }

    /**
     * Returns the service fee for {@code serviceId} and {@code amount},
     * or {@code 0.00 EGP} during an active promotion for that biller.
     */
    public Money feeFor(UUID serviceId, Money amount) {
        FeeRule rule = rules.findByServiceId(serviceId)
                .orElseThrow(() -> new IllegalStateException(
                        "No fee rule configured for service " + serviceId));
        if (promotion.isActiveFor(billerCodeOf(rule))) {
            return Money.zeroEgp();
        }
        FeeStrategy strategy = strategies.get(rule.getRuleType());
        if (strategy == null) {
            throw new IllegalStateException(
                    "No fee strategy configured for rule type " + rule.getRuleType());
        }
        return strategy.calculate(amount);
    }

    /** Returns principal {@code amount} plus {@link #feeFor(UUID, Money)}. */
    public Money totalFor(UUID serviceId, Money amount) {
        return amount.add(feeFor(serviceId, amount));
    }

    private static String billerCodeOf(FeeRule rule) {
        BillerService service = rule.getService();
        return service != null && service.getBiller() != null
                ? service.getBiller().getCode()
                : null;
    }
}
