package com.paylink.payment;

public class Refunded extends PaymentStateBase {
    @Override
    public String getName() {
        return "REFUNDED";
    }
}
