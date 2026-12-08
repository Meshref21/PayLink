package com.paylink.fraud;

import com.paylink.account.Customer;
import com.paylink.payment.Payment;
import com.paylink.shared.money.Money;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.Hibernate;

/** Small helpers shared by the rules. */
final class FraudSupport {
    private static final UUID NIL = new UUID(0L, 0L);

    private FraudSupport() {}

    /** 5000 -> "5,000.00" (no currency). */
    static String money(Money m) {
        return String.format(Locale.ROOT, "%,.2f", m.amount());
    }

    /** The payment id, or a nil UUID when the payment is not saved yet. */
    static UUID idOf(Payment payment) {
        return payment.getId() == null ? NIL : payment.getId();
    }

    /**
     * The payer as a Customer, or empty when the payer is an agent or staff member.
     * Payment.customer is typed User and may be a lazy proxy, so it is unwrapped first.
     */
    static Optional<Customer> customerOf(Payment payment) {
        Object payer = Hibernate.unproxy(payment.getCustomer());
        return payer instanceof Customer customer ? Optional.of(customer) : Optional.empty();
    }
}