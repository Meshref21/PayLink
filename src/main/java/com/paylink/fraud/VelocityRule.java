package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.account.Customer;
import com.paylink.account.CustomerRepository;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(40)
public class VelocityRule implements FraudRule {

    private final PaymentRepository payments;
    private final CustomerRepository customers;
    private final ConfigService config;
    private final Clock clock;

    public VelocityRule(PaymentRepository payments, CustomerRepository customers,
                        ConfigService config, Clock clock) {
        this.payments = payments;
        this.customers = customers;
        this.config = config;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "Velocity";
    }

    @Override
    public FraudResult check(Payment payment) {
        Optional<Customer> found = FraudSupport.customerOf(payment);
        if (found.isEmpty()) {
            return FraudResult.pass(); // agents/staff: nowhere to store a temporary block
        }
        Customer customer = found.get();

        Instant now = clock.instant();
        int max = config.getInt("velocity.max_payments");
        int windowSeconds = config.getInt("velocity.window_seconds");
        int blockMinutes = config.getInt("velocity.block_minutes");

        long earlier = payments.countCustomerPaymentsSince(
                customer.getId(), now.minusSeconds(windowSeconds), FraudSupport.idOf(payment));

        // earlier + this one > max  <=>  earlier >= max
        if (earlier < max) {
            return FraudResult.pass();
        }
        customer.setBlockedUntil(now.plus(Duration.ofMinutes(blockMinutes)));
        customers.save(customer);
        return FraudResult.reject("Too many payments: more than " + max + " in "
                + windowSeconds + " seconds. Account blocked for " + blockMinutes + " minutes");
    }
}