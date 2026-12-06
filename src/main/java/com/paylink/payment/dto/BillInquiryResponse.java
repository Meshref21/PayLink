package com.paylink.payment.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Response payload for bill inquiry showing amount due, fee, and total (FR-8). */
public record BillInquiryResponse(
    UUID inquiryId,
    String billerCode,
    String serviceType,
    BigDecimal amount,
    BigDecimal fee,
    BigDecimal total,
    String currency,
    String billerStatus,
    String message) {}
