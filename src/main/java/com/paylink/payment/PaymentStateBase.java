package com.paylink.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class PaymentStateBase implements PaymentState {
    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentStateBase.class);

    protected IllegalPaymentTransitionException illegal(Payment payment, String action) {
        LOGGER.warn("Illegal payment transition: payment={}, state={}, action={}",
                payment.getId(), getName(), action);
        return new IllegalPaymentTransitionException(payment.getId(), getName(), action);
    }

    @Override
    public void holdFunds(Payment payment) {
        throw illegal(payment, "holdFunds");
    }

    @Override
    public void reject(Payment payment) {
        throw illegal(payment, "reject");
    }

    @Override
    public void sendToBiller(Payment payment) {
        throw illegal(payment, "sendToBiller");
    }

    @Override
    public void complete(Payment payment) {
        throw illegal(payment, "complete");
    }

    @Override
    public void fail(Payment payment) {
        throw illegal(payment, "fail");
    }

    @Override
    public void markUnknown(Payment payment) {
        throw illegal(payment, "markUnknown");
    }

    @Override
    public void refund(Payment payment) {
        throw illegal(payment, "refund");
    }
}
