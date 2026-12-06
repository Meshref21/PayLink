package com.paylink.payment;

public interface PaymentState {
    String getName();

    void holdFunds(Payment payment);

    void reject(Payment payment);

    void sendToBiller(Payment payment);

    void complete(Payment payment);

    void fail(Payment payment);

    void markUnknown(Payment payment);

    void refund(Payment payment);
}
