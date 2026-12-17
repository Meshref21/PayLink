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

@Entity
@Table(name = "payment_event_outbox")
@Getter
@Setter
public class PaymentOutboxEntry {

  @Id
  private UUID id;

  @Column(name = "event_type", nullable = false, length = 64)
  private String eventType;

  @Column(nullable = false, columnDefinition = "text")
  private String payload;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(name = "attempt_count", nullable = false)
  private int attemptCount;

  @Column(name = "last_error", columnDefinition = "text")
  private String lastError;

  protected PaymentOutboxEntry() {}

  public PaymentOutboxEntry(UUID id, String eventType, String payload) {
    this.id = id;
    this.eventType = eventType;
    this.payload = payload;
  }

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
  }
}
