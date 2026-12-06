package com.paylink.payment;

public class Rejected extends PaymentStateBase {
    @Override
    public String getName() {
        return "REJECTED";
    }
}
