package com.paylink.payment;

public class SentToBiller extends PaymentStateBase {
    @Override
    public String getName() {
        return "SENT_TO_BILLER";
    }

    @Override
    public void complete(Payment payment) {
        payment.transitionTo(PaymentStatus.COMPLETED.toState());
    }

    @Override
    public void fail(Payment payment) {
        payment.transitionTo(PaymentStatus.FAILED.toState());
    }

    @Override
    public void markUnknown(Payment payment) {
        payment.transitionTo(PaymentStatus.UNKNOWN.toState());
    }
}
