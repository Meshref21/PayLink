package com.paylink.reconciliation;

/** Value object representing one difference found when comparing PayLink with a settlement file. */
public record Discrepancy(
    String referenceCode,
    DiscrepancyKind kind,
    String paylinkValue,
    String settlementValue) {}
