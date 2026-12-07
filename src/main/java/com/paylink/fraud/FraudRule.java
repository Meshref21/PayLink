package com.paylink.fraud;

import com.paylink.payment.Payment;

public interface FraudRule {

    FraudResult check(Payment payment);

    default String ruleName() {
        return getClass().getSimpleName();
    }
}