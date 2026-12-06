package com.paylink.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Persisted idempotency key stored in the same transaction as the payment hold
 * (FR-10, Hard Case #1).
 */
@Entity
@Table(name = "idempotency_keys")
@Getter
@Setter
public class IdempotencyRecord {

  @Id
  @Column(name = "idempotency_key", nullable = false, length = 128)
  private String idempotencyKey;

  @Column(name = "user_id")
  private UUID userId;

  @Column(name = "request_hash", nullable = false, length = 64)
  private String requestHash;

  @Column(name = "payment_id")
  private UUID paymentId;

  @Column(name = "original_result", columnDefinition = "text")
  private String originalResult;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected IdempotencyRecord() {}

  /** Creates a new idempotency record tied to a held payment. */
  public IdempotencyRecord(
      String idempotencyKey,
      UUID userId,
      String requestHash,
      UUID paymentId,
      String originalResult) {
    this.idempotencyKey = idempotencyKey;
    this.userId = userId;
    this.requestHash = requestHash;
    this.paymentId = paymentId;
    this.originalResult = originalResult;
  }

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
  }
}
