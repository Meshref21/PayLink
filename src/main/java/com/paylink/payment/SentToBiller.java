package com.paylink.payment;

public class SentToBiller extends PaymentStateBase {
    @Override
    public String getName() {
        return "SENT_TO_BILLER";
    }

    @Override
    public void complete(Payment payment) {
        payment.transitionTo(new Completed());
    }

    @Override
    public void fail(Payment payment) {
        payment.transitionTo(new Failed());
    }

    @Override
    public void markUnknown(Payment payment) {
        payment.transitionTo(new Unknown());
    }
}
