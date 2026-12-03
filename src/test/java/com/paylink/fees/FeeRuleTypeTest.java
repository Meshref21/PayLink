package com.paylink.fees;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class FeeRuleTypeTest {

    /** Must stay in sync with the CHECK constraint on fee_rules.rule_type (V1). */
    @Test
    void valuesMatchDatabaseCheckConstraint() {
        assertThat(Arrays.stream(FeeRuleType.values()).map(Enum::name))
                .containsExactlyInAnyOrder("FIXED", "PERCENTAGE", "TIERED");
    }
}
