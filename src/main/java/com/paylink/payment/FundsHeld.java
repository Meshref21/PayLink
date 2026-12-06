package com.paylink.payment;

public class FundsHeld extends PaymentStateBase {
    @Override
    public String getName() {
        return "FUNDS_HELD";
    }

    @Override
    public void sendToBiller(Payment payment) {
        payment.transitionTo(PaymentStatus.SENT_TO_BILLER.toState());
    }
}
