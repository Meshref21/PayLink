package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.paylink.ConfigService;
import com.paylink.account.CustomerRepository;
import com.paylink.payment.PaymentRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

/** The chain order comes from @Order on the rule beans: Blocked -> Single -> Daily -> Velocity. */
class FraudRuleOrderTest {

    @Test
    void ordersAreBlockedSingleDailyVelocity() {
        Clock clock = Clock.systemUTC();
        ConfigService config = mock(ConfigService.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        CustomerRepository customers = mock(CustomerRepository.class);

        List<FraudRule> rules = new ArrayList<>(List.of(
                new VelocityRule(payments, customers, config, clock),
                new DailyLimitRule(payments, config, clock),
                new SinglePaymentLimitRule(config),
                new BlockedAccountRule(customers, clock)));

        AnnotationAwareOrderComparator.sort(rules);

        assertThat(rules).extracting(FraudRule::name)
                .containsExactly("BlockedAccount", "SinglePaymentLimit", "DailyLimit", "Velocity");
    }
}