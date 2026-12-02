package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** JOINED inheritance round-trips: each subtype persists and reads back concretely. */
@DataJpaTest
@Testcontainers
class UserInheritanceTest {

  @Container
  @ServiceConnection
  static final PostgreSQLContainer<?> postgres =
      new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired
  private UserRepository users;

  @Test
  void customerRoundTripsWithOwnTable() {
    Customer customer = new Customer();
    customer.setFullName("Sara");
    customer.setPhoneNumber("0100000001");
    customer.setPasswordHash("h");
    users.saveAndFlush(customer);

    User reloaded = users.findByPhoneNumber("0100000001").orElseThrow();
    assertThat(reloaded).isInstanceOf(Customer.class);
    assertThat(reloaded.getRole()).isEqualTo(Role.CUSTOMER);
  }

  @Test
  void agentRoundTripsWithAgentCode() {
    Agent agent = new Agent();
    agent.setFullName("Shop");
    agent.setPhoneNumber("0100000002");
    agent.setPasswordHash("h");
    agent.setAgentCode("AG-1");
    users.saveAndFlush(agent);

    User reloaded = users.findByPhoneNumber("0100000002").orElseThrow();
    assertThat(reloaded).isInstanceOf(Agent.class);
    assertThat(((Agent) reloaded).getCommissionRate()).isEqualByComparingTo("0.40");
  }

  @Test
  void adminRoundTripsWithoutWalletFields() {
    Admin admin = new Admin();
    admin.setFullName("Boss");
    admin.setPhoneNumber("0100000003");
    admin.setPasswordHash("h");
    users.saveAndFlush(admin);

    assertThat(users.findByPhoneNumber("0100000003").orElseThrow()).isInstanceOf(Admin.class);
  }

  @Test
  void supportEmployeeRoundTrips() {
    SupportEmployee support = new SupportEmployee();
    support.setFullName("Help");
    support.setPhoneNumber("0100000004");
    support.setPasswordHash("h");
    users.saveAndFlush(support);

    assertThat(users.findByPhoneNumber("0100000004").orElseThrow())
        .isInstanceOf(SupportEmployee.class);
  }
}
