package com.paylink.fraud;

import com.paylink.audit.AuditRecorder;
import com.paylink.payment.Payment;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Runs the rules in order and stops at the first REJECT. Only decides: it never changes
 * the payment status (the orchestrator does that).
 */
@Component
public class FraudRuleChain {

    private final List<FraudRule> rules;
    private final AuditRecorder auditRecorder;

    public FraudRuleChain(List<FraudRule> rules, AuditRecorder auditRecorder) {
        this.rules = List.copyOf(rules);
        this.auditRecorder = auditRecorder;
    }

    public FraudResult check(Payment payment) {
        for (FraudRule rule : rules) {
            FraudResult result = rule.check(payment);
            if (!result.passed()) {
                // ASSUMED AuditRecorder signature: replace with the real one
                auditRecorder.record("SYSTEM", "FRAUD_REJECT", "PAYMENT",
                        String.valueOf(payment.getId()), rule.name() + ": " + result.reason());
                return result;
            }
        }
        return FraudResult.pass();
    }
}