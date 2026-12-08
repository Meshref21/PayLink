package com.paylink.fraud;

import com.paylink.account.AccountStatus;
import com.paylink.account.Customer;
import com.paylink.account.CustomerRepository;
import com.paylink.payment.Payment;
import java.time.Clock;
import java.time.Instant;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(10)
public class BlockedAccountRule implements FraudRule {

    private final CustomerRepository customers;
    private final Clock clock;

    public BlockedAccountRule(CustomerRepository customers, Clock clock) {
        this.customers = customers;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "BlockedAccount";
    }

    @Override
    public FraudResult check(Payment payment) {
        Customer customer = FraudSupport.customerOf(payment, customers);
        if (customer.getStatus() == AccountStatus.BLOCKED) {
            return FraudResult.reject("Account is blocked. Please contact support");
        }
        Instant blockedUntil = customer.getBlockedUntil();
        if (blockedUntil != null && clock.instant().isBefore(blockedUntil)) {
            return FraudResult.reject("Account is temporarily blocked until " + blockedUntil
                    + " because of too many payments in a short time");
        }
        return FraudResult.pass();
    }
}