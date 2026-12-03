package com.paylink.fees;

import com.paylink.config.ConfigService;
import com.paylink.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

class PercentageFeeTest {

    private final ConfigService config = Mockito.mock(ConfigService.class);
    private final PercentageFee fee = new PercentageFee(config);

    @BeforeEach
    void seededValues() {
        Mockito.when(config.get("fee.percentage.rate")).thenReturn("0.015");
        Mockito.when(config.get("fee.percentage.min")).thenReturn("1.00");
    }

    @Test
    void typeIsPercentage() {
        assertThat(fee.type()).isEqualTo(FeeRuleType.PERCENTAGE);
    }

    @ParameterizedTest(name = "{0} EGP -> fee {1} EGP")
    @CsvSource({
            "100.00,   1.50",   // 1.5% of 100
            "350.00,   5.25",
            "1000.00, 15.00",
            "20.00,    1.00",   // 0.30 -> minimum 1.00 applies
            "5.00,     1.00",   // smallest allowed payment -> minimum
            "66.67,    1.00",   // 1.00005 -> 1.00
            "100.10,   1.50",   // 1.5015  -> 1.50 (HALF_UP)
            "100.70,   1.51"    // 1.5105  -> 1.51 (HALF_UP)
    })
    void appliesRateWithMinimumAndRounding(String amount, String expected) {
        assertThat(fee.calculate(Money.egp(amount))).isEqualTo(Money.egp(expected));
    }

    @Test
    void feeIsNeverBelowConfiguredMinimum() {
        Mockito.when(config.get("fee.percentage.min")).thenReturn("2.00");

        assertThat(fee.calculate(Money.egp("100"))).isEqualTo(Money.egp("2.00"));
    }
}
