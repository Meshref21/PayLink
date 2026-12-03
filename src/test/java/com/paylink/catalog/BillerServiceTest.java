package com.paylink.catalog;

import com.paylink.shared.money.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class BillerServiceTest {

    private final Biller biller = new Biller("ElectroCo", "ELECTROCO");

    private BillerService electricity() {
        return new BillerService(biller, "ELECTRICITY",
                new BigDecimal("5.00"), new BigDecimal("10000.00"));
    }

    @Test
    void keepsConstructorValues() {
        BillerService service = electricity();

        assertThat(service.getId()).isNotNull();
        assertThat(service.getBiller()).isSameAs(biller);
        assertThat(service.getType()).isEqualTo("ELECTRICITY");
        assertThat(service.getMinAmount()).isEqualByComparingTo("5.00");
        assertThat(service.getMaxAmount()).isEqualByComparingTo("10000.00");
        assertThat(service.isActive()).isTrue();
    }

    @Test
    void exposesLimitsAsEgpMoney() {
        BillerService service = electricity();

        assertThat(service.minMoney()).isEqualTo(Money.egp("5.00"));
        assertThat(service.maxMoney()).isEqualTo(Money.egp("10000.00"));
    }

    @Test
    void moneyHelpersCompareCorrectlyForLimitChecks() {
        BillerService service = electricity();

        assertThat(Money.egp("4.99").isLessThan(service.minMoney())).isTrue();
        assertThat(Money.egp("5.00").isGreaterThanOrEqual(service.minMoney())).isTrue();
        assertThat(Money.egp("10000.01").isGreaterThan(service.maxMoney())).isTrue();
    }

    @Test
    void canBeDisabled() {
        BillerService service = electricity();

        service.setActive(false);

        assertThat(service.isActive()).isFalse();
    }
}
