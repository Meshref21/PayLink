package com.paylink.catalog;

import jakarta.persistence.*;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "biller_services")
public class BillerService {
    @Id private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "biller_id")
    private Biller biller;
    @Column(nullable = false) private String type;
    @Column(name = "min_amount", nullable = false) private BigDecimal minAmount;
    @Column(name = "max_amount", nullable = false) private BigDecimal maxAmount;
    @Column(nullable = false) private boolean active = true;

    protected BillerService() {}
    public BillerService(Biller biller, String type, BigDecimal min, BigDecimal max) {
        this.id = UUID.randomUUID(); this.biller = biller; this.type = type;
        this.minAmount = min; this.maxAmount = max;
    }

    public UUID getId() { return id; }
    public Biller getBiller() { return biller; }
    public String getType() { return type; }
    public BigDecimal getMinAmount() { return minAmount; }
    public BigDecimal getMaxAmount() { return maxAmount; }
    public Money minMoney() { return Money.of(minAmount, Money.EGP); }
    public Money maxMoney() { return Money.of(maxAmount, Money.EGP); }
    public boolean isActive() { return active; }
    public void setType(String type) { this.type = type; }
    public void setMinAmount(BigDecimal minAmount) { this.minAmount = minAmount; }
    public void setMaxAmount(BigDecimal maxAmount) { this.maxAmount = maxAmount; }
    public void setActive(boolean active) { this.active = active; }
}
