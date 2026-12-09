package com.paylink.biller.topupnet.dto;

/** Initial 202 Accepted response returned by TopUpNet on top-up initiation. */
public record TopUpNetTopUpResponse(
    String transactionId,
    String referenceId,
    String status,
    String message) {}
