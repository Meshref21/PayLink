package com.paylink.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** A money-holding business user earning commission on collected payments (§2). */
@Entity
@Table(name = "agents")
@PrimaryKeyJoinColumn(name = "user_id")
@Getter
@Setter
public class Agent extends User {

  @Column(name = "agent_code", nullable = false, unique = true)
  private String agentCode;

  @Column(name = "commission_rate", nullable = false, precision = 5, scale = 4)
  private BigDecimal commissionRate;

  public Agent() {
    setRole(Role.AGENT);
    setVerificationLevel(VerificationLevel.BASIC);
    setStatus(AccountStatus.ACTIVE);
    setCommissionRate(new BigDecimal("0.40"));
  }
}
