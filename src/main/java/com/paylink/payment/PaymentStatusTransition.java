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

/** Audit trail of every state transition on a {@link Payment} (ERD: payment_status_transitions). */
@Entity
@Table(name = "payment_status_transitions")
@Getter
@Setter
public class PaymentStatusTransition {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "payment_id", nullable = false)
  private Payment payment;

  @Enumerated(EnumType.STRING)
  @Column(name = "from_state", length = 20)
  private PaymentStatus fromState;

  @Enumerated(EnumType.STRING)
  @Column(name = "to_state", nullable = false, length = 20)
  private PaymentStatus toState;

  @Column(length = 255)
  private String reason;

  @Column(name = "changed_at", nullable = false, updatable = false)
  private Instant changedAt;

  protected PaymentStatusTransition() {}

  /** Creates a transition record between two payment states. */
  public PaymentStatusTransition(
      Payment payment, PaymentStatus fromState, PaymentStatus toState, String reason) {
    this.payment = payment;
    this.fromState = fromState;
    this.toState = toState;
    this.reason = reason;
  }

  @PrePersist
  void onCreate() {
    changedAt = Instant.now();
  }
}
