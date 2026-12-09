package com.paylink.biller.topupnet.dto;

import com.paylink.payment.PaymentStatus;

/** Acknowledgement returned by PayLink's TopUpNet callback endpoint. */
public record TopUpNetCallbackResponse(
    String result,
    String referenceId,
    PaymentStatus paymentStatus) {}
