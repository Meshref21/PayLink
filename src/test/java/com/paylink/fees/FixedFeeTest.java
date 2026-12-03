package com.paylink.fees;

import com.paylink.config.ConfigService;
import com.paylink.shared.money.Money;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

class FixedFeeTest {

    private final ConfigService config = Mockito.mock(ConfigService.class);
    private final FixedFee fee = new FixedFee(config);

    @Test
    void typeIsFixed() {
        assertThat(fee.type()).isEqualTo(FeeRuleType.FIXED);
    }

    @Test
    void returnsConfiguredAmountRegardlessOfBillAmount() {
        Mockito.when(config.get("fee.fixed.amount")).thenReturn("2.50");

        assertThat(fee.calculate(Money.egp("5"))).isEqualTo(Money.egp("2.50"));
        assertThat(fee.calculate(Money.egp("350"))).isEqualTo(Money.egp("2.50"));
        assertThat(fee.calculate(Money.egp("10000"))).isEqualTo(Money.egp("2.50"));
    }

    @Test
    void followsConfigChangeWithoutRedeploy() {
        Mockito.when(config.get("fee.fixed.amount")).thenReturn("3.00");

        assertThat(fee.calculate(Money.egp("100"))).isEqualTo(Money.egp("3.00"));
    }
}
