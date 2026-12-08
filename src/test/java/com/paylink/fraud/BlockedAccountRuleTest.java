package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.account.AccountStatus;
import com.paylink.account.Customer;
import com.paylink.account.User;
import com.paylink.account.VerificationLevel;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class BlockedAccountRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private final BlockedAccountRule rule = new BlockedAccountRule(Clock.fixed(NOW, ZoneOffset.UTC));

    private Customer customer(AccountStatus status, Instant blockedUntil) {
        Customer c = FraudFixtures.customer(VerificationLevel.BASIC);
        c.setStatus(status);
        c.setBlockedUntil(blockedUntil);
        return c;
    }

    @Test
    void activeAccountWithNoTemporaryBlockPasses() {
        Customer c = customer(AccountStatus.ACTIVE, null);

        assertThat(rule.check(FraudFixtures.payment(c, "100.00")).passed()).isTrue();
    }

    @Test
    void manuallyBlockedAccountIsRejected() {
        Customer c = customer(AccountStatus.BLOCKED, null);

        FraudResult result = rule.check(FraudFixtures.payment(c, "100.00"));

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo("Account is blocked. Please contact support");
    }

    @Test
    void temporaryBlockInTheFutureIsRejectedWithTheEndTime() {
        Customer c = customer(AccountStatus.ACTIVE, NOW.plusSeconds(1));

        FraudResult result = rule.check(FraudFixtures.payment(c, "100.00"));

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo(
                "Account is temporarily blocked until 2026-12-07T10:00:01Z"
                        + " because of too many payments in a short time");
    }

    @Test
    void temporaryBlockEndingExactlyNowPasses() {
        Customer c = customer(AccountStatus.ACTIVE, NOW);

        assertThat(rule.check(FraudFixtures.payment(c, "100.00")).passed()).isTrue();
    }

    @Test
    void expiredTemporaryBlockPasses() {
        Customer c = customer(AccountStatus.ACTIVE, NOW.minusSeconds(1));

        assertThat(rule.check(FraudFixtures.payment(c, "100.00")).passed()).isTrue();
    }

    @Test
    void activeNonCustomerPayerPasses() {
        User agent = FraudFixtures.nonCustomer();

        assertThat(rule.check(FraudFixtures.payment(agent, "100.00")).passed()).isTrue();
    }

    @Test
    void manuallyBlockedNonCustomerPayerIsRejected() {
        User agent = FraudFixtures.nonCustomer();
        agent.setStatus(AccountStatus.BLOCKED);

        FraudResult result = rule.check(FraudFixtures.payment(agent, "100.00"));

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo("Account is blocked. Please contact support");
    }
}