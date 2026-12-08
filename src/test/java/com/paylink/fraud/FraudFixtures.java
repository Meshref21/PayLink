package com.paylink.fraud;

import com.paylink.account.AccountStatus;
import com.paylink.account.Customer;
import com.paylink.account.User;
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

    /** A payer that is not a Customer (stands in for an agent or staff member). */
    static User nonCustomer() {
        User u = new User() {};
        u.setId(UUID.randomUUID());
        u.setStatus(AccountStatus.ACTIVE);
        u.setVerificationLevel(VerificationLevel.BASIC);
        return u;
    }

    static Payment payment(User payer, String amount) {
        Payment p = new Payment(PaymentStatus.INITIATED);
        p.setId(UUID.randomUUID());
        p.setReferenceCode("PAY-" + p.getId());
        p.setCustomer(payer);
        p.setAmount(new BigDecimal(amount));
        return p;
    }
}