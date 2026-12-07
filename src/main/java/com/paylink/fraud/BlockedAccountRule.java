package com.paylink.fraud;

import com.paylink.account.AccountStatus;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.payment.Payment;
import java.time.Clock;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class BlockedAccountRule implements FraudRule {

    private final UserRepository users;
    private final Clock clock;

    public BlockedAccountRule(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Override
    public FraudResult check(Payment payment) {
        User customer = users.findById(payment.getCustomer().getId())
                .orElseThrow(() -> new IllegalStateException("Payment customer was not found"));
        if (customer.getStatus() == AccountStatus.BLOCKED) {
            return FraudResult.reject("Account is blocked");
        }
        if (customer.getBlockedUntil() != null
                && customer.getBlockedUntil().isAfter(clock.instant())) {
            return FraudResult.reject("Account is temporarily blocked");
        }
        return FraudResult.pass();
    }
}