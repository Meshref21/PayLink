package com.paylink.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** An internal staff member handling customer support and holding no wallet (§2). */
@Entity
@Table(name = "support_employees")
@PrimaryKeyJoinColumn(name = "user_id")
@Getter
@Setter
public class SupportEmployee extends User {

  @Column(length = 64)
  private String department;

  public SupportEmployee() {
    setRole(Role.SUPPORT);
    setVerificationLevel(VerificationLevel.BASIC);
    setStatus(AccountStatus.ACTIVE);
  }
}
