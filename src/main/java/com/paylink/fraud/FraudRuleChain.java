package com.paylink.fraud;

import com.paylink.audit.AuditRecorder;
import com.paylink.payment.Payment;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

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
                String paymentId = Objects.requireNonNull(
                        payment.getId(), "Payment must have an ID before fraud rejection")
                        .toString();
                auditRecorder.record(
                        "user:" + payment.getCustomer().getId(),
                        "FRAUD_REJECTED",
                        rule.ruleName() + ": " + result.reason(),
                        "PAYMENT",
                        paymentId);
                return result;
            }
        }
        return FraudResult.pass();
    }
}