package com.paylink.payment;

public class Completed extends PaymentStateBase {
    @Override
    public String getName() {
        return "COMPLETED";
    }

    /** FR-27: a Completed charge can be refunded after support approves the request. */
    @Override
    public void refund(Payment payment) {
        payment.transitionTo(PaymentStatus.REFUNDED.toState());
    }
}
