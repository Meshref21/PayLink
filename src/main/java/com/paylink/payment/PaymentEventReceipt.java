package com.paylink.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(
    name = "payment_event_receipts",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_payment_event_receipt_consumer",
            columnNames = {"event_id", "consumer_name"}))
@Getter
@Setter
public class PaymentEventReceipt {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Column(name = "consumer_name", nullable = false, length = 64)
  private String consumerName;

  @Column(name = "processed_at", nullable = false, updatable = false)
  private Instant processedAt;

  protected PaymentEventReceipt() {}

  public PaymentEventReceipt(UUID eventId, String consumerName) {
    this.eventId = eventId;
    this.consumerName = consumerName;
    this.processedAt = Instant.now();
  }
}
