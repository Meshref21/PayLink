package com.paylink.biller;

/** Translates PayLink biller operations into a biller's protocol. */
public interface BillerAdapter {

    BillerResponse inquire(BillerRequest request);

    BillerResponse pay(BillerRequest request);

    BillerResponse queryStatus(String reference);
}
