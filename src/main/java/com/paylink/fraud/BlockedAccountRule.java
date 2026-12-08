package com.paylink.fraud;

import com.paylink.account.AccountStatus;
import com.paylink.account.Customer;
import com.paylink.account.User;
import com.paylink.payment.Payment;
import java.time.Clock;
import java.time.Instant;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(10)
public class BlockedAccountRule implements FraudRule {

    private final Clock clock;

    public BlockedAccountRule(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String name() {
        return "BlockedAccount";
    }

    @Override
    public FraudResult check(Payment payment) {
        User payer = payment.getCustomer();
        if (payer.getStatus() == AccountStatus.BLOCKED) {
            return FraudResult.reject("Account is blocked. Please contact support");
        }
        Instant blockedUntil = FraudSupport.customerOf(payment)
                .map(Customer::getBlockedUntil)
                .orElse(null);
        if (blockedUntil != null && clock.instant().isBefore(blockedUntil)) {
            return FraudResult.reject("Account is temporarily blocked until " + blockedUntil
                    + " because of too many payments in a short time");
        }
        return FraudResult.pass();
    }
}