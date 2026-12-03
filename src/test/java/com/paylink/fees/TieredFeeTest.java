package com.paylink.fees;

import com.paylink.config.ConfigService;
import com.paylink.shared.money.Money;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

class TieredFeeTest {

    private final ConfigService config = Mockito.mock(ConfigService.class);
    private final TieredFee fee = new TieredFee(config);

    @BeforeEach
    void seededValues() {
        Mockito.when(config.get("fee.tiered.threshold")).thenReturn("200.00");
        Mockito.when(config.get("fee.tiered.low")).thenReturn("2.00");
        Mockito.when(config.get("fee.tiered.high")).thenReturn("4.00");
    }

    @Test
    void typeIsTiered() {
        assertThat(fee.type()).isEqualTo(FeeRuleType.TIERED);
    }

    @ParameterizedTest(name = "{0} EGP -> fee {1} EGP")
    @CsvSource({
            "5.00,     2.00",
            "199.99,   2.00",
            "200.00,   2.00",   // boundary: "2 EGP up to 200" is inclusive
            "200.01,   4.00",   // first value above the threshold
            "1000.00,  4.00",
            "10000.00, 4.00"
    })
    void picksTierByAmount(String amount, String expected) {
        assertThat(fee.calculate(Money.egp(amount))).isEqualTo(Money.egp(expected));
    }

    @Test
    void followsConfiguredThreshold() {
        Mockito.when(config.get("fee.tiered.threshold")).thenReturn("100.00");

        assertThat(fee.calculate(Money.egp("150"))).isEqualTo(Money.egp("4.00"));
    }
}
