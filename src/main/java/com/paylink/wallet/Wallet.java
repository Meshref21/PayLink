package com.paylink.wallet;

import com.paylink.account.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * A customer's or agent's wallet (ERD: wallets). Balances are never stored here —
 * they are always computed from {@link LedgerEntry} rows. Exactly one wallet per
 * user (ERD: users ||--|| wallets), created at registration.
 *
 * <p>Getters/setters are Lombok-generated ({@code @Data} is deliberately not used on
 * entities: generated equals/hashCode/toString can trigger lazy loading).</p>
 */
@Entity
@Table(name = "wallets")
@Getter
@Setter
public class Wallet {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** The owner (ERD: users ||--|| wallets "owns" — 1:1, enforced by the unique FK). */
  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, unique = true)
  private User user;

  @Column(nullable = false, length = 3)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private WalletStatus status;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
    updatedAt = createdAt;
  }

  @PreUpdate
  void onUpdate() {
    updatedAt = Instant.now();
  }

  /** Convenience accessor; safe on a lazy proxy (the id needs no initialization). */
  public UUID getUserId() {
    return user != null ? user.getId() : null;
  }
}
