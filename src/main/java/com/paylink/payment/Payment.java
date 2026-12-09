package com.paylink.payment;

import com.paylink.account.User;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Wallet;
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
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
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
    @Setter(AccessLevel.NONE)
    @Column(name = "state", nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "input_values", columnDefinition = "text")
    private String inputValues;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Status re-queries already made while the payment is Unknown. */
    @Column(name = "retry_attempts", nullable = false)
    private int retryAttempts;

    /** When the next re-query is due; null when none is planned. */
    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Transient
    private PaymentState state;

    protected Payment() {
    }

    public Payment(PaymentStatus status) {
        this.status = status;
        this.state = status.toState();
    }

    @PostLoad
    void onLoad() {
        state = status.toState();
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

    public PaymentState getState() {
        if (state == null && status != null) {
            state = status.toState();
        }
        return state;
    }

    public void transitionTo(PaymentState next) {
        state = next;
        status = PaymentStatus.valueOf(next.getName());
    }

    public void holdFunds() {
        getState().holdFunds(this);
    }

    public void reject() {
        getState().reject(this);
    }

    public void sendToBiller() {
        getState().sendToBiller(this);
    }

    public void complete() {
        getState().complete(this);
    }

    public void fail() {
        getState().fail(this);
    }

    public void markUnknown() {
        getState().markUnknown(this);
    }

    public void refund() {
        getState().refund(this);
    }

    public Money getAmountMoney() {
        return Money.of(amount, Money.EGP);
    }

    public Money getFeeAmountMoney() {
        return Money.of(feeAmount, Money.EGP);
    }

    public Money getTotalAmountMoney() {
        return Money.of(totalAmount, Money.EGP);
    }
}
