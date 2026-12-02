package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class StaffSeederIntegrationTest extends AbstractAccountIntegrationTest {

  @Test
  void staffAccountsArePersistedWithEncodedPasswordsAndNoWallets() throws Exception {
    User admin = users.findByPhoneNumber("01999999991").orElseThrow();
    User support = users.findByPhoneNumber("01999999992").orElseThrow();
    long existingUserCount = users.count();

    assertThat(admin).isInstanceOf(Admin.class);
    assertThat(support).isInstanceOf(SupportEmployee.class);
    assertThat(admins.findById(admin.getId())).isPresent();
    assertThat(supportEmployees.findById(support.getId())).isPresent();
    assertThat(wallets.findByUser_Id(admin.getId())).isEmpty();
    assertThat(wallets.findByUser_Id(support.getId())).isEmpty();
    assertThat(passwordEncoder.matches("Admin-test-password-123", admin.getPasswordHash())).isTrue();
    assertThat(passwordEncoder.matches("Support-test-password-123", support.getPasswordHash()))
        .isTrue();

    assertLoginSucceeds("01999999991", "Admin-test-password-123", "ADMIN");
    assertLoginSucceeds("01999999992", "Support-test-password-123", "SUPPORT");

    staffSeeder.run(new DefaultApplicationArguments());
    assertThat(users.count()).isEqualTo(existingUserCount);
    assertThat(users.findByPhoneNumber("01999999991").orElseThrow().getId())
        .isEqualTo(admin.getId());
    assertThat(users.findByPhoneNumber("01999999992").orElseThrow().getId())
        .isEqualTo(support.getId());
  }
}
