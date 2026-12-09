package com.paylink.biller.topupnet.dto;

import java.math.BigDecimal;

/** Asynchronous top-up request payload sent to TopUpNet. */
public record TopUpNetTopUpRequest(
    String referenceId,
    String phoneNumber,
    BigDecimal amount,
    String currency,
    String callbackUrl) {}
