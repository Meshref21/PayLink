package com.paylink.payment;

public class Unknown extends PaymentStateBase {
    @Override
    public String getName() {
        return "UNKNOWN";
    }

    @Override
    public void complete(Payment payment) {
        payment.transitionTo(PaymentStatus.COMPLETED.toState());
    }

    @Override
    public void fail(Payment payment) {
        payment.transitionTo(PaymentStatus.FAILED.toState());
    }
}
