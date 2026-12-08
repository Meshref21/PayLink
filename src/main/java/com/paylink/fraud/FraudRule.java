package com.paylink.fraud;

import com.paylink.payment.Payment;

/** One step of the fraud chain. Implementations are stateless Spring beans with an @Order. */
public interface FraudRule {

    /** Short name used in the audit log. */
    String name();

    FraudResult check(Payment payment);
}