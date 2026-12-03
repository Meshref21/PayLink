package com.paylink.fees;

import com.paylink.ConfigService;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.shared.money.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeeServiceTest {

    private final FeeRuleRepository rules = Mockito.mock(FeeRuleRepository.class);
    private final ConfigService config = Mockito.mock(ConfigService.class);
    private final FeeStrategy fixed = stubStrategy(FeeRuleType.FIXED, "2.50");
    private final FeeStrategy percentage = stubStrategy(FeeRuleType.PERCENTAGE, "1.50");
    private final FeeStrategy tiered = stubStrategy(FeeRuleType.TIERED, "4.00");
    private FeeService service;

    private final UUID serviceId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        stubPromotion("false", "NONE", "2026-01-01T00:00:00", "2026-01-01T00:00:00");
        service = serviceAt("2026-01-15T12:00:00Z");
    }

    @Test
    void usesStrategyMatchingTheServiceRule() {
        ruleOf(FeeRuleType.PERCENTAGE, "TOPUPNET");

        assertThat(service.feeFor(serviceId, Money.egp("100"))).isEqualTo(Money.egp("1.50"));
    }

    @Test
    void routesEachRuleTypeToItsOwnStrategy() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");
        assertThat(service.feeFor(serviceId, Money.egp("100"))).isEqualTo(Money.egp("2.50"));

        ruleOf(FeeRuleType.TIERED, "NETCO");
        assertThat(service.feeFor(serviceId, Money.egp("100"))).isEqualTo(Money.egp("4.00"));
    }

    @Test
    void totalIsAmountPlusFee() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");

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

    @Test
    void returnsZeroFeeDuringActivePromotionWindowIncludingBoundaries() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");

        for (String instant : List.of(
                "2026-01-01T00:00:00Z",
                "2026-01-15T12:00:00Z",
                "2026-01-31T23:59:59Z")) {
            FeeService activeService = serviceAt(instant);
            assertThat(activeService.feeFor(serviceId, Money.egp("350.00")))
                    .isEqualTo(Money.zeroEgp());
            assertThat(activeService.totalFor(serviceId, Money.egp("350.00")))
                    .isEqualTo(Money.egp("350.00"));
        }
    }

    @Test
    void appliesNormalFeeBeforePromotionStart() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        FeeService beforeWindow = serviceAt("2025-12-31T23:59:59Z");

        assertThat(beforeWindow.feeFor(serviceId, Money.egp("350.00"))).isEqualTo(Money.egp("2.50"));
        assertThat(beforeWindow.totalFor(serviceId, Money.egp("350.00")))
                .isEqualTo(Money.egp("352.50"));
    }

    @Test
    void appliesNormalFeeAfterPromotionEnd() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        FeeService afterWindow = serviceAt("2026-02-01T00:00:00Z");

        assertThat(afterWindow.feeFor(serviceId, Money.egp("350.00"))).isEqualTo(Money.egp("2.50"));
        assertThat(afterWindow.totalFor(serviceId, Money.egp("350.00")))
                .isEqualTo(Money.egp("352.50"));
    }

    @Test
    void appliesNormalFeeWhenPromotionDisabled() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");
        stubPromotion("false", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");

        assertThat(service.feeFor(serviceId, Money.egp("350.00"))).isEqualTo(Money.egp("2.50"));
    }

    @Test
    void appliesNormalFeeForDifferentBillerCode() {
        ruleOf(FeeRuleType.FIXED, "AQUACO");
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");

        assertThat(service.feeFor(serviceId, Money.egp("350.00"))).isEqualTo(Money.egp("2.50"));
    }

    @Test
    void failsClearlyWhenPromotionDatesAreMalformedOrInverted() {
        ruleOf(FeeRuleType.FIXED, "ELECTROCO");
        stubPromotion("true", "ELECTROCO", "invalid-date", "2026-01-31T23:59:59");

        assertThatThrownBy(() -> service.feeFor(serviceId, Money.egp("350.00")))
                .isInstanceOf(IllegalStateException.class);

        stubPromotion("true", "ELECTROCO", "2026-02-01T00:00:00", "2026-01-01T00:00:00");

        assertThatThrownBy(() -> service.feeFor(serviceId, Money.egp("350.00")))
                .isInstanceOf(IllegalStateException.class);
    }

    // ----- helpers -----

    private FeeService serviceAt(String utcIsoInstant) {
        Clock clock = Clock.fixed(Instant.parse(utcIsoInstant), ZoneOffset.UTC);
        return new FeeService(
                rules,
                List.of(fixed, percentage, tiered),
                new PromotionPolicy(config, clock));
    }

    private void stubPromotion(String enabled, String billerCode, String start, String end) {
        Mockito.when(config.get("promotion.enabled")).thenReturn(enabled);
        Mockito.when(config.get("promotion.biller_code")).thenReturn(billerCode);
        Mockito.when(config.get("promotion.start")).thenReturn(start);
        Mockito.when(config.get("promotion.end")).thenReturn(end);
    }

    private void ruleOf(FeeRuleType type, String billerCode) {
        Biller biller = Mockito.mock(Biller.class);
        Mockito.when(biller.getCode()).thenReturn(billerCode);
        BillerService billerService = Mockito.mock(BillerService.class);
        Mockito.when(billerService.getBiller()).thenReturn(biller);
        FeeRule rule = Mockito.mock(FeeRule.class);
        Mockito.when(rule.getRuleType()).thenReturn(type);
        Mockito.when(rule.getService()).thenReturn(billerService);
        Mockito.when(rules.findByServiceId(serviceId)).thenReturn(Optional.of(rule));
    }

    private static FeeStrategy stubStrategy(FeeRuleType type, String fee) {
        return new FeeStrategy() {
            @Override
            public FeeRuleType type() {
                return type;
            }

            @Override
            public Money calculate(Money amount) {
                return Money.egp(fee);
            }
        };
    }
}
