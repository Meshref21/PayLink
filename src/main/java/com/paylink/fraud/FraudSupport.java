package com.paylink.fraud;

import com.paylink.account.Customer;
import com.paylink.account.CustomerRepository;
import com.paylink.payment.Payment;
import com.paylink.shared.money.Money;
import java.util.Locale;
import java.util.UUID;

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

    /** Loads the Customer behind the payment (Payment.customer is a lazy User reference). */
    static Customer customerOf(Payment payment, CustomerRepository customers) {
        return customers.findById(payment.getCustomer().getId())
                .orElseThrow(() -> new IllegalStateException(
                        "Payment " + payment.getId() + " does not belong to a customer account"));
    }
}