package com.paylink.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.paylink.account.VerificationLevel;
import com.paylink.audit.AuditRecorder;
import com.paylink.payment.Payment;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FraudRuleChainTest {

    @Mock AuditRecorder audit;

    private final Payment payment =
            FraudFixtures.payment(FraudFixtures.customer(VerificationLevel.BASIC), "100.00");
    private final List<String> calls = new ArrayList<>();

    /** In-memory fake rule that records that it was called. */
    private FraudRule rule(String name, FraudResult result) {
        return new FraudRule() {
            public String name() { return name; }
            public FraudResult check(Payment p) { calls.add(name); return result; }
        };
    }

    @Test
    void allPassRunsEveryRuleInOrderAndPasses() {
        var chain = new FraudRuleChain(List.of(
                rule("A", FraudResult.pass()), rule("B", FraudResult.pass()),
                rule("C", FraudResult.pass())), audit);

        assertThat(chain.check(payment).passed()).isTrue();
        assertThat(calls).containsExactly("A", "B", "C");
        verifyNoInteractions(audit);
    }

    @Test
    void firstRejectWinsAndLaterRulesAreNotCalled() {
        var chain = new FraudRuleChain(List.of(
                rule("A", FraudResult.pass()),
                rule("B", FraudResult.reject("B said no")),
                rule("C", FraudResult.reject("C said no"))), audit);

        FraudResult result = chain.check(payment);

        assertThat(result.passed()).isFalse();
        assertThat(result.reason()).isEqualTo("B said no");
        assertThat(calls).containsExactly("A", "B");
    }

    @Test
    void rejectionIsAuditedWithRuleNameReasonAndPaymentReference() {
        var chain = new FraudRuleChain(List.of(rule("B", FraudResult.reject("B said no"))), audit);

        chain.check(payment);

        // real signature: record(who, action, why, entityType, entityId)
        verify(audit).record("SYSTEM", "FRAUD_REJECT", "B: B said no",
                "PAYMENT", payment.getReferenceCode());
    }
}