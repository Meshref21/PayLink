package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paylink.account.AccountStatus;
import com.paylink.account.Customer;
import com.paylink.account.UserRepository;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BlockedAccountRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final Customer customer = new Customer();
    private final Payment payment = new Payment(PaymentStatus.INITIATED);
    private final BlockedAccountRule rule = new BlockedAccountRule(
            users, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        customer.setId(UUID.randomUUID());
        payment.setCustomer(customer);
        when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
    }

    @Test
    void passesForAnActiveUnblockedAccount() {
        customer.setStatus(AccountStatus.ACTIVE);

        assertThat(rule.check(payment)).isEqualTo(FraudResult.pass());
    }

    @Test
    void rejectsAManuallyBlockedAccountWithAReadableReason() {
        customer.setStatus(AccountStatus.BLOCKED);

        assertThat(rule.check(payment))
                .isEqualTo(FraudResult.reject("Account is blocked"));
    }

    @Test
    void rejectsAnAccountUntilItsTemporaryBlockExpires() {
        customer.setStatus(AccountStatus.ACTIVE);
        customer.setBlockedUntil(NOW.plusSeconds(1));

        assertThat(rule.check(payment))
                .isEqualTo(FraudResult.reject("Account is temporarily blocked"));
    }

    @Test
    void passesOnceTheTemporaryBlockHasExpired() {
        customer.setStatus(AccountStatus.ACTIVE);
        customer.setBlockedUntil(NOW);

        assertThat(rule.check(payment)).isEqualTo(FraudResult.pass());
    }
}