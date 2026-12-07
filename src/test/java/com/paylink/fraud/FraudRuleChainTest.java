package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.paylink.account.Customer;
import com.paylink.audit.AuditRecorder;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentStatus;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class FraudRuleChainTest {

    private final AuditRecorder auditRecorder = mock(AuditRecorder.class);

    @Test
    void runsRulesInTheInjectedOrder() {
        Payment payment = payment();
        FraudRule first = mock(FraudRule.class);
        FraudRule second = mock(FraudRule.class);
        FraudRule third = mock(FraudRule.class);
        when(first.check(payment)).thenReturn(FraudResult.pass());
        when(second.check(payment)).thenReturn(FraudResult.pass());
        when(third.check(payment)).thenReturn(FraudResult.pass());
        FraudRuleChain chain = new FraudRuleChain(List.of(first, second, third), auditRecorder);

        assertThat(chain.check(payment)).isEqualTo(FraudResult.pass());

        InOrder order = inOrder(first, second, third);
        order.verify(first).check(payment);
        order.verify(second).check(payment);
        order.verify(third).check(payment);
        verifyNoInteractions(auditRecorder);
    }

    @Test
    void returnsAndAuditsTheFirstRejectionWithoutCallingLaterRules() {
        UUID paymentId = UUID.randomUUID();
        Payment payment = payment();
        payment.setId(paymentId);
        FraudRule first = namedRule("BlockedAccountRule", FraudResult.pass());
        FraudRule rejectingRule = namedRule(
                "DailyLimitRule", FraudResult.reject("Daily limit exceeded"));
        FraudRule laterRule = mock(FraudRule.class);
        FraudRuleChain chain = new FraudRuleChain(
                List.of(first, rejectingRule, laterRule), auditRecorder);

        assertThat(chain.check(payment))
                .isEqualTo(FraudResult.reject("Daily limit exceeded"));

        verify(laterRule, never()).check(payment);
        verify(auditRecorder).record(
                "user:" + payment.getCustomer().getId(),
                "FRAUD_REJECTED",
                "DailyLimitRule: Daily limit exceeded",
                "PAYMENT",
                paymentId.toString());
    }

    private static FraudRule namedRule(String name, FraudResult result) {
        return new FraudRule() {
            @Override
            public FraudResult check(Payment payment) {
                return result;
            }

            @Override
            public String ruleName() {
                return name;
            }
        };
    }

    private static Payment payment() {
        Customer customer = new Customer();
        customer.setId(UUID.randomUUID());
        Payment payment = new Payment(PaymentStatus.INITIATED);
        payment.setCustomer(customer);
        return payment;
    }
}