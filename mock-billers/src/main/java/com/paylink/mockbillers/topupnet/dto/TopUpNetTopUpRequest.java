package com.paylink.mockbillers.topupnet.dto;

import java.math.BigDecimal;

public record TopUpNetTopUpRequest(
    String referenceId,
    String phoneNumber,
    BigDecimal amount,
    String currency,
    String callbackUrl) {}
