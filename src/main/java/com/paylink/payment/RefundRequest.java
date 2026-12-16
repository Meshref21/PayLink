package com.paylink.payment;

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
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * A customer's request to refund a Completed payment (FR-27). It stays PENDING until a
 * Support Employee approves or rejects it; approval is the only thing that moves the
 * payment to REFUNDED and credits the wallet.
 */
@Entity
@Table(name = "refund_requests")
@Getter
@Setter
public class RefundRequest {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "payment_id", nullable = false)
  private Payment payment;

  @Column(name = "customer_id", nullable = false)
  private UUID customerId;

  @Column(nullable = false, length = 500)
  private String reason;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private RefundRequestStatus status;

  @Column(name = "requested_at", nullable = false, updatable = false)
  private Instant requestedAt;

  @Column(name = "reviewed_by")
  private UUID reviewedBy;

  @Column(name = "reviewed_at")
  private Instant reviewedAt;

  @Column(name = "review_note", length = 500)
  private String reviewNote;

  protected RefundRequest() {}

  public RefundRequest(Payment payment, UUID customerId, String reason) {
    this.payment = payment;
    this.customerId = customerId;
    this.reason = reason;
    this.status = RefundRequestStatus.PENDING;
  }

  @PrePersist
  void onCreate() {
    if (requestedAt == null) {
      requestedAt = Instant.now();
    }
    if (status == null) {
      status = RefundRequestStatus.PENDING;
    }
  }
}
