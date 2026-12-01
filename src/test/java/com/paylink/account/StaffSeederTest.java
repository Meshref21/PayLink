package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.wallet.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/** The seeder runs during context startup; these assert its outcome and idempotency. */
@SpringBootTest
class StaffSeederTest {

  @Autowired
  private UserRepository users;

  @Autowired
  private WalletRepository wallets;

  @Autowired
  private StaffSeeder staffSeeder;

  @Value("${staff.admin-phone}")
  private String adminPhone;

  @Value("${staff.support-phone}")
  private String supportPhone;

  @Test
  void seededStaffExistWithoutWallets() {
    User admin = users.findByPhoneNumber(adminPhone).orElseThrow();
    assertThat(admin).isInstanceOf(Admin.class);
    User support = users.findByPhoneNumber(supportPhone).orElseThrow();
    assertThat(support).isInstanceOf(SupportEmployee.class);

    assertThat(wallets.findByUser_Id(admin.getId())).isEmpty();
    assertThat(wallets.findByUser_Id(support.getId())).isEmpty();
  }

  @Test
  void seedingIsIdempotent() {
    long adminsBefore = users.findAll().stream().filter(u -> u instanceof Admin).count();

    staffSeeder.run(null);

    long adminsAfter = users.findAll().stream().filter(u -> u instanceof Admin).count();
    assertThat(adminsAfter).isEqualTo(adminsBefore);
  }
}
