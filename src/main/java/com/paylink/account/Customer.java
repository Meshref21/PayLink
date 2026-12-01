package com.paylink.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** A money-holding individual user with a per-customer daily limit override (§2). */
@Entity
@Table(name = "customers")
@PrimaryKeyJoinColumn(name = "user_id")
@Getter
@Setter
public class Customer extends User {

  @Column(name = "daily_limit_override", precision = 12, scale = 2)
  private BigDecimal dailyLimitOverride;

  public Customer() {
    setRole(Role.CUSTOMER);
    setVerificationLevel(VerificationLevel.BASIC);
    setStatus(AccountStatus.ACTIVE);
  }
}
