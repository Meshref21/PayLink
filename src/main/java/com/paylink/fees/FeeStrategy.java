package com.paylink.fees;

import com.paylink.shared.money.Money;

public interface FeeStrategy {

    FeeRuleType type();

    Money calculate(Money amount);
}
