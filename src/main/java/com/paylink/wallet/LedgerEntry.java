package com.paylink.wallet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One immutable money movement (ERD: ledger_entries). Rows are never updated or
 * deleted: a balance is the sum of its entries (FR-5). The unique reference_code
 * is what reconciliation and support use to match movements. {@code hold} is an
 * association because holds live in this module; references to other modules
 * (payment, commission) stay plain UUIDs so this package does not depend on them.
 */
@Entity
@Setter
@Getter
@Table(name = "ledger_entries")
public class LedgerEntry {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "wallet_id", nullable = false)
  private Wallet wallet;

  /** The hold that generated this entry, if any (ERD: holds |o--o{ ledger_entries). */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "hold_id")
  private Hold hold;

  @Column(name = "payment_id")
  private UUID paymentId;

  @Column(name = "commission_id")
  private UUID commissionId;

  @Enumerated(EnumType.STRING)
  @Column(name = "entry_type", nullable = false, length = 32)
  private LedgerEntryType entryType;

  @Enumerated(EnumType.STRING)
  @Column(name = "balance_bucket", nullable = false, length = 16)
  private BalanceBucket balanceBucket;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private EntryDirection direction;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(nullable = false, length = 3)
  private String currency;

  @Column(name = "reference_code", nullable = false, unique = true, length = 64)
  private String referenceCode;

  @Column(columnDefinition = "text")
  private String description;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
  }

  /** Convenience accessor; safe on a lazy proxy (the id needs no initialization). */
  public UUID getHoldId() {
    return hold != null ? hold.getId() : null;
  }
}
