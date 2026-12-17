package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.paylink.audit.AuditRecorder;
import com.paylink.wallet.WalletService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

class FailedPaymentRefundTest {

    private final WalletService walletService = mock(WalletService.class);
    private final PaymentStatusTransitionRepository transitions =
            mock(PaymentStatusTransitionRepository.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final FailedPaymentRefund refund =
            new FailedPaymentRefund(walletService, transitions, audit);
    private final UUID holdId = UUID.randomUUID();

    private static Payment payment(PaymentStatus status) {
        Payment payment = new Payment(status);
        payment.setId(UUID.randomUUID());
        payment.setReferenceCode("PAY-1");
        return payment;
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"SENT_TO_BILLER", "UNKNOWN"})
    void refundFailsReleasesHoldAndEndsInTerminalRefunded(PaymentStatus from) {
        Payment payment = payment(from);

        Payment result = refund.refund(payment, from, holdId, "user:1", "Biller rejected");

        assertThat(result).isSameAs(payment);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);

        verify(walletService, times(1)).releaseHold(holdId);

        ArgumentCaptor<PaymentStatusTransition> saved =
                ArgumentCaptor.forClass(PaymentStatusTransition.class);
        verify(transitions, times(2)).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(
                        PaymentStatusTransition::getFromState,
                        PaymentStatusTransition::getToState)
                .containsExactly(
                        tuple(from, PaymentStatus.FAILED),
                        tuple(PaymentStatus.FAILED, PaymentStatus.REFUNDED));

        verify(audit).record(
                "user:1",
                "PAYMENT_REFUNDED",
                "Payment PAY-1 failed and refunded: Biller rejected",
                "PAYMENT",
                "PAY-1");
    }

    @Test
    void refundingAnAlreadyRefundedPaymentIsRejectedAndReleasesNothing() {
        Payment payment = payment(PaymentStatus.SENT_TO_BILLER);
        refund.refund(payment, PaymentStatus.SENT_TO_BILLER, holdId, "SYSTEM", "no");

        assertThatThrownBy(() ->
                refund.refund(payment, PaymentStatus.SENT_TO_BILLER, holdId, "SYSTEM", "no"))
                .isInstanceOf(IllegalPaymentTransitionException.class);

        verify(walletService, times(1)).releaseHold(holdId);
        verify(audit, times(1)).record(any(), any(), any(), any(), any());
    }

    @Test
    void completedPaymentCannotBeRefunded() {
        Payment payment = payment(PaymentStatus.COMPLETED);

        assertThatThrownBy(() ->
                refund.refund(payment, PaymentStatus.FAILED, holdId, "SYSTEM", "no"))
                .isInstanceOf(IllegalPaymentTransitionException.class);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verifyNoInteractions(walletService, transitions, audit);
    }
}
