package com.paylink.reconciliation;

import java.math.BigDecimal;

/** One parsed row from a biller's nightly settlement CSV ({@code PAID} or {@code FAILED}). */
public record SettlementRecord(String referenceCode, BigDecimal amount, String status) {}
