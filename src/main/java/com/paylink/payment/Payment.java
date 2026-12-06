package com.paylink.payment;

import com.paylink.account.User;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.wallet.Wallet;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "payments")
@Getter
@Setter
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "reference_code", nullable = false, unique = true, length = 64)
    private String referenceCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id")
    private User agent;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "biller_id")
    private Biller biller;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false)
    private BillerService service;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "fee_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal feeAmount;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "input_values", columnDefinition = "text")
    private String inputValues;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Transient
    private PaymentState state;

    protected Payment() {
    }

    public Payment(PaymentStatus status) {
        this.status = status;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void transitionTo(PaymentState next) {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void holdFunds() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void reject() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void sendToBiller() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void complete() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void fail() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void markUnknown() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public void refund() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public com.paylink.shared.money.Money getAmountMoney() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public com.paylink.shared.money.Money getFeeAmountMoney() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }

    public com.paylink.shared.money.Money getTotalAmountMoney() {
        throw new UnsupportedOperationException("Step A: implementation deferred");
    }
}
