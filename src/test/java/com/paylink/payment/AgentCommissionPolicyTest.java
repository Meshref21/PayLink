package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.Agent;
import com.paylink.audit.AuditRecorder;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AgentCommissionPolicyTest {

    private final ConfigService config = mock(ConfigService.class);
    private final WalletService walletService = mock(WalletService.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final AgentCommissionPolicy policy =
            new AgentCommissionPolicy(config, walletService, audit);

    private final UUID agentId = UUID.randomUUID();
    private final UUID agentWalletId = UUID.randomUUID();
    private Agent agent;
    private Wallet agentWallet;
    private Payment payment;

    @BeforeEach
    void setUp() {
        agent = new Agent();
        agent.setId(agentId);
        agentWallet = new Wallet();
        agentWallet.setId(agentWalletId);
        when(walletService.walletOfUser(agentId)).thenReturn(agentWallet);

        payment = new Payment(PaymentStatus.SENT_TO_BILLER);
        payment.setId(UUID.randomUUID());
        payment.setReferenceCode("PAY-COMM-1");
        payment.setAgent(agent);
        payment.setFeeAmount(new BigDecimal("2.50"));
    }

    @Test
    void customerPaymentEarnsNoCommission() {
        payment.setAgent(null);

        assertThat(policy.commissionFor(payment).isZero()).isTrue();
        assertThat(policy.creditOnCompletion(payment, "user:1").isZero()).isTrue();

        verifyNoInteractions(walletService, audit);
    }

    @Test
    void agentCompletionCreditsFortyPercentOfFeeToAgentsWalletAndAudits() {
        Money credited = policy.creditOnCompletion(payment, "agent:" + agentId);

        assertThat(credited).isEqualTo(Money.egp("1.00"));
        verify(walletService).walletOfUser(agentId);
        verify(walletService).creditCommission(
                agentWalletId,
                payment.getId(),
                Money.egp("1.00"),
                "Agent commission for payment PAY-COMM-1");
        verify(audit).record(
                eq("agent:" + agentId),
                eq("COMMISSION_CREDITED"),
                contains("1.00"),
                eq("PAYMENT"),
                eq("PAY-COMM-1"));
    }

    @Test
    void creditsTheAgentsOwnWalletEvenIfThePaymentWalletDiffers() {
        Wallet payerWallet = new Wallet();
        payerWallet.setId(UUID.randomUUID());
        payment.setWallet(payerWallet);

        policy.creditOnCompletion(payment, "agent:" + agentId);

        verify(walletService).walletOfUser(agentId);
        verify(walletService).creditCommission(
                eq(agentWalletId), eq(payment.getId()), eq(Money.egp("1.00")), anyString());
    }

    @Test
    void configuredRateOverridesTheAgentsStoredRate() {
        when(config.getDecimal("commission.agent.percentage")).thenReturn(new BigDecimal("0.30"));

        assertThat(policy.commissionFor(payment)).isEqualTo(Money.egp("0.75"));
    }

    @Test
    void fallsBackToAgentsStoredRateWhenConfigIsMissing() {
        when(config.getDecimal("commission.agent.percentage"))
                .thenThrow(new IllegalStateException("Missing configuration key"));

        assertThat(policy.commissionFor(payment)).isEqualTo(Money.egp("1.00"));
    }

    @Test
    void fallsBackToDefaultRateWhenConfigAndAgentRateAreUnavailable() {
        agent.setCommissionRate(null);
        when(config.getDecimal("commission.agent.percentage"))
                .thenThrow(new IllegalStateException("Missing configuration key"));

        assertThat(policy.commissionFor(payment)).isEqualTo(Money.egp("1.00"));
    }

    @Test
    void roundsHalfUpToTwoDecimals() {
        payment.setFeeAmount(new BigDecimal("0.03"));
        assertThat(policy.commissionFor(payment)).isEqualTo(Money.egp("0.01"));

        payment.setFeeAmount(new BigDecimal("1.25"));
        assertThat(policy.commissionFor(payment)).isEqualTo(Money.egp("0.50"));
    }

    @Test
    void zeroFeePromotionEarnsNoCommission() {
        payment.setFeeAmount(BigDecimal.ZERO);

        assertThat(policy.creditOnCompletion(payment, "agent:" + agentId).isZero()).isTrue();

        verifyNoInteractions(walletService, audit);
    }

    @Test
    void commissionThatRoundsToZeroWritesNoLedgerEntry() {
        payment.setFeeAmount(new BigDecimal("0.01"));

        assertThat(policy.commissionFor(payment)).isEqualTo(Money.zeroEgp());
        assertThat(policy.creditOnCompletion(payment, "agent:" + agentId).isZero()).isTrue();

        verify(walletService, never()).creditCommission(any(), any(), any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void nullFeeEarnsNoCommission() {
        payment.setFeeAmount(null);

        assertThat(policy.creditOnCompletion(payment, "agent:" + agentId).isZero()).isTrue();

        verifyNoInteractions(walletService, audit);
    }
}
