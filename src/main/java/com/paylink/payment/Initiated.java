package com.paylink.payment;

public class Initiated extends PaymentStateBase {
    @Override
    public String getName() {
        return "INITIATED";
    }

    @Override
    public void holdFunds(Payment payment) {
        payment.transitionTo(PaymentStatus.FUNDS_HELD.toState());
    }

    @Override
    public void reject(Payment payment) {
        payment.transitionTo(PaymentStatus.REJECTED.toState());
    }
}
