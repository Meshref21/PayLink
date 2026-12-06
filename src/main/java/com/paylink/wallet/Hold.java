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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Money reserved for an in-flight payment (ERD: holds). A hold is placed before the
 * biller is called (FR-12) and is later released (payment failed) or converted
 * (payment completed). Exactly one hold per payment (payment_id is unique).
 *
 * <p>Getters/setters are Lombok-generated ({@code @Data} is deliberately not used on
 * entities: generated equals/hashCode/toString can trigger lazy loading).</p>
 */
@Entity
@Table(name = "holds")
@Getter
@Setter
public class Hold {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "wallet_id", nullable = false)
  private Wallet wallet;

  @Column(name = "payment_id", nullable = false, unique = true)
  private UUID paymentId;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(nullable = false, length = 3)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private HoldStatus status;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  /** ERD requires expires_at; the duration is a placeholder policy (team to confirm). */
  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "resolved_at")
  private Instant resolvedAt;

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
  }

    /** Response of POST /wallet/topup: ledger reference and the resulting balance. */
    public static record TopUpResponse(String referenceCode, BigDecimal amount, BigDecimal newBalance) {}
}
