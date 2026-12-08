package com.paylink.fraud;

import com.paylink.account.Customer;
import com.paylink.account.VerificationLevel;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.util.UUID;

final class FraudFixtures {
    private FraudFixtures() {}

    static Customer customer(VerificationLevel level) {
        Customer c = new Customer();
        c.setId(UUID.randomUUID());
        c.setVerificationLevel(level);
        return c;
    }

    static Payment payment(Customer customer, String amount) {
        Payment p = new Payment(PaymentStatus.INITIATED);
        p.setId(UUID.randomUUID());
        p.setCustomer(customer);
        p.setAmount(new BigDecimal(amount));
        return p;
    }
}