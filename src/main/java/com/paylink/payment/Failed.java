package com.paylink.payment;

public class Failed extends PaymentStateBase {
    @Override
    public String getName() {
        return "FAILED";
    }
}
