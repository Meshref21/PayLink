package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(4)
public class VelocityRule implements FraudRule {

    private final ConfigService config;
    private final PaymentRepository payments;
    private final UserRepository users;
    private final Clock clock;

    public VelocityRule(
            ConfigService config, PaymentRepository payments, UserRepository users, Clock clock) {
        this.config = config;
        this.payments = payments;
        this.users = users;
        this.clock = clock;
    }

    @Override
    public FraudResult check(Payment payment) {
        int maximumPayments = config.getInt("velocity.max_payments");
        int windowSeconds = config.getInt("velocity.window_seconds");
        int blockMinutes = config.getInt("velocity.block_minutes");
        Instant now = clock.instant();
        long recentPayments = payments.countCustomerPaymentsBetween(
                payment.getCustomer().getId(),
                now.minus(Duration.ofSeconds(windowSeconds)),
                now,
                payment.getId());
        if (recentPayments < maximumPayments) {
            return FraudResult.pass();
        }

        User customer = users.findById(payment.getCustomer().getId())
                .orElseThrow(() -> new IllegalStateException("Payment customer was not found"));
        customer.setBlockedUntil(now.plus(Duration.ofMinutes(blockMinutes)));
        users.save(customer);
        return FraudResult.reject(
                "More than " + maximumPayments + " payments in " + windowSeconds
                        + " seconds; account blocked for " + blockMinutes + " minutes");
    }
}