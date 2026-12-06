package com.paylink.fees;

import com.paylink.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeeServiceTest {

    private final FeeRuleRepository rules = Mockito.mock(FeeRuleRepository.class);
    private final FeeStrategy fixed = stubStrategy(FeeRuleType.FIXED, "2.50");
    private final FeeStrategy percentage = stubStrategy(FeeRuleType.PERCENTAGE, "1.50");
    private final FeeStrategy tiered = stubStrategy(FeeRuleType.TIERED, "4.00");
    private FeeService service;

    private final UUID serviceId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new FeeService(rules, List.of(fixed, percentage, tiered));
    }

    @Test
    void usesStrategyMatchingTheServiceRule() {
        ruleOf(FeeRuleType.PERCENTAGE);

        assertThat(service.feeFor(serviceId, Money.egp("100"))).isEqualTo(Money.egp("1.50"));
    }

    @Test
    void routesEachRuleTypeToItsOwnStrategy() {
        ruleOf(FeeRuleType.FIXED);
        assertThat(service.feeFor(serviceId, Money.egp("100"))).isEqualTo(Money.egp("2.50"));

        ruleOf(FeeRuleType.TIERED);
        assertThat(service.feeFor(serviceId, Money.egp("100"))).isEqualTo(Money.egp("4.00"));
    }

    @Test
    void totalIsAmountPlusFee() {
        ruleOf(FeeRuleType.FIXED);

        // the example from the brief: 350.00 + 2.50 = 352.50
        assertThat(service.totalFor(serviceId, Money.egp("350.00"))).isEqualTo(Money.egp("352.50"));
    }

    @Test
    void failsClearlyWhenServiceHasNoFeeRule() {
        Mockito.when(rules.findByServiceId(serviceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.feeFor(serviceId, Money.egp("100")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(serviceId.toString());
    }

    // ----- helpers -----

    private void ruleOf(FeeRuleType type) {
        FeeRule rule = Mockito.mock(FeeRule.class);
        Mockito.when(rule.getRuleType()).thenReturn(type);
        Mockito.when(rules.findByServiceId(serviceId)).thenReturn(Optional.of(rule));
    }

    private static FeeStrategy stubStrategy(FeeRuleType type, String fee) {
        return new FeeStrategy() {
            @Override public FeeRuleType type() { return type; }
            @Override public Money calculate(Money amount) { return Money.egp(fee); }
        };
    }
}
