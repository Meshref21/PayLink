package com.paylink.payment;

import com.paylink.account.User;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** Persisted bill inquiry showing amount, fee, and total before paying (FR-8). */
@Entity
@Table(name = "bill_inquiries")
@Getter
@Setter
public class BillInquiry {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false)
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "biller_id", nullable = false)
  private Biller biller;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "service_id", nullable = false)
  private BillerService service;

  @Column(name = "input_values", nullable = false, columnDefinition = "text")
  private String inputValues;

  @Column(name = "principal_amount", nullable = false, precision = 12, scale = 2)
  private BigDecimal principalAmount;

  @Column(name = "fee_amount", nullable = false, precision = 12, scale = 2)
  private BigDecimal feeAmount;

  @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
  private BigDecimal totalAmount;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
  }
}
