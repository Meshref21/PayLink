package com.paylink.account;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the fixed staff accounts (admin + support) at startup if missing.
 * Staff hold NO wallet by design (docs/user-model-design.md §3). Idempotent:
 * an existing phone number short-circuits creation.
 */
@Component
public class StaffSeeder implements ApplicationRunner {

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;

  @Value("${staff.admin-phone}")
  private String adminPhone;

  @Value("${staff.admin-password}")
  private String adminPassword;

  @Value("${staff.support-phone}")
  private String supportPhone;

  @Value("${staff.support-password}")
  private String supportPassword;

  public StaffSeeder(UserRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (!users.existsByPhoneNumber(adminPhone)) {
      Admin admin = new Admin();
      admin.setFullName("PayLink Admin");
      admin.setPhoneNumber(adminPhone);
      admin.setPasswordHash(passwordEncoder.encode(adminPassword));
      users.save(admin);
    }
    if (!users.existsByPhoneNumber(supportPhone)) {
      SupportEmployee support = new SupportEmployee();
      support.setFullName("PayLink Support");
      support.setPhoneNumber(supportPhone);
      support.setPasswordHash(passwordEncoder.encode(supportPassword));
      users.save(support);
    }
  }
}
