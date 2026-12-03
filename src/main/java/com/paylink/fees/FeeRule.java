package com.paylink.fees;

import com.paylink.catalog.BillerService;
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
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "fee_rules")
public class FeeRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false, unique = true)
    private BillerService service;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 20)
    private FeeRuleType ruleType;

    protected FeeRule() {}

    public FeeRule(BillerService service, FeeRuleType ruleType) {
        this.service = service;
        this.ruleType = ruleType;
    }

    public UUID getId() {
        return id;
    }

    public BillerService getService() {
        return service;
    }

    public FeeRuleType getRuleType() {
        return ruleType;
    }
}
