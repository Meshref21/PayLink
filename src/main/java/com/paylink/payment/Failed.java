package com.paylink.payment;

public class Failed extends PaymentStateBase {
    @Override
    public String getName() {
        return "FAILED";
    }

    @Override
    public void refund(Payment payment) {
        payment.transitionTo(PaymentStatus.REFUNDED.toState());
    }
}
