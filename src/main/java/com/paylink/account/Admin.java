package com.paylink.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** An internal staff member who administers the platform and holds no wallet (§2). */
@Entity
@Table(name = "admins")
@PrimaryKeyJoinColumn(name = "user_id")
@Getter
@Setter
public class Admin extends User {

  @Column(name = "admin_level", length = 16)
  private String adminLevel;

  public Admin() {
    setRole(Role.ADMIN);
    setVerificationLevel(VerificationLevel.BASIC);
    setStatus(AccountStatus.ACTIVE);
  }
}
