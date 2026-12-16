package com.paylink.payment;

import com.paylink.ConfigService;
import com.paylink.account.Agent;
import com.paylink.account.User;
import com.paylink.audit.AuditRecorder;
import com.paylink.shared.money.Money;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Single implementation of the FR-17 agent commission rule: an agent earns 40% of the
 * service fee (rate read from configuration) only when a payment reaches
 * {@code COMPLETED}.
 *
 * <p>Both the synchronous/callback completion path in {@link PaymentOrchestrator} and the
 * re-query completion path in {@link RetryCommand} call
 * {@link #creditOnCompletion(Payment, String)}, so the calculation, the credited wallet
 * and the audit entry cannot drift apart. Callers must invoke it inside the transaction
 * that marks the payment {@code COMPLETED}: the commission ledger entry, the audit row
 * and the state change commit or roll back together.</p>
 */
final class AgentCommissionPolicy {

    static final String CONFIG_KEY = "commission.agent.percentage";
    static final BigDecimal DEFAULT_RATE = new BigDecimal("0.40");

    private final ConfigService configService;
    private final WalletService walletService;
    private final AuditRecorder auditRecorder;

    AgentCommissionPolicy(
            ConfigService configService,
            WalletService walletService,
            AuditRecorder auditRecorder) {
        this.configService = configService;
        this.walletService = walletService;
        this.auditRecorder = auditRecorder;
    }

    /**
     * Commission due for the payment, or zero when the payer is not an agent, the fee is
     * not positive, or the rounded commission is not positive.
     */
    Money commissionFor(Payment payment) {
        if (payment.getAgent() == null || payment.getFeeAmount() == null) {
            return Money.zeroEgp();
        }
        Money fee = payment.getFeeAmountMoney();
        if (!fee.isPositive()) {
            return Money.zeroEgp();
        }
        return fee.multiply(resolveRate(payment.getAgent()));
    }

    /**
     * Credits the FR-17 commission, if any, to the paying agent's own wallet and records
     * the {@code COMMISSION_CREDITED} audit row. Returns the credited amount (zero when
     * no commission is due).
     */
    Money creditOnCompletion(Payment payment, String actorWho) {
        Money commission = commissionFor(payment);
        if (!commission.isPositive()) {
            return commission;
        }
        User agent = payment.getAgent();
        UUID walletId = walletService.walletOfUser(agent.getId()).getId();
        String description = "Agent commission for payment " + payment.getReferenceCode();
        walletService.creditCommission(walletId, payment.getId(), commission, description);
        if (auditRecorder != null) {
            auditRecorder.record(
                    actorWho,
                    "COMMISSION_CREDITED",
                    "Credited " + commission + " commission for "
                            + payment.getReferenceCode(),
                    "PAYMENT",
                    payment.getReferenceCode());
        }
        return commission;
    }

    /**
     * Configured rate first ({@code commission.agent.percentage}), then the agent's own
     * stored rate, then the 40% default. Missing or unreadable configuration falls back
     * instead of failing an already-completed payment.
     */
    BigDecimal resolveRate(User agentUser) {
        if (configService != null) {
            try {
                BigDecimal configured = configService.getDecimal(CONFIG_KEY);
                if (configured != null) {
                    return configured;
                }
            } catch (RuntimeException ignored) {
                // Missing/unreadable config: fall through to the agent rate / default.
            }
        }
        if (agentUser instanceof Agent agent && agent.getCommissionRate() != null) {
            return agent.getCommissionRate();
        }
        return DEFAULT_RATE;
    }
}
