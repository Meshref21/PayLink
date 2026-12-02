package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.UUID;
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
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  @Autowired private UserRepository users;
  @Autowired private EntityManager entityManager;

  @Test
  void customerRoundTripsWithOwnTable() {
    Customer customer = new Customer();
    prepare(customer, "customer");
    customer.setDailyLimitOverride(new java.math.BigDecimal("2500.00"));
    users.saveAndFlush(customer);
    UUID customerId = customer.getId();

    entityManager.clear();
    User reloaded = users.findById(customerId).orElseThrow();

    assertThat(reloaded).isInstanceOf(Customer.class);
    assertThat(reloaded.getRole()).isEqualTo(Role.CUSTOMER);
    assertThat(reloaded.getVerificationLevel()).isEqualTo(VerificationLevel.BASIC);
    assertThat(((Customer) reloaded).getDailyLimitOverride())
        .isEqualByComparingTo("2500.00");
    assertThat(reloaded.getCreatedAt()).isNotNull();
    assertThat(reloaded.getUpdatedAt()).isNotNull();
  }

  @Test
  void agentRoundTripsWithAgentCodeAndCommissionRate() {
    Agent agent = new Agent();
    prepare(agent, "agent");
    agent.setAgentCode("AG-" + UUID.randomUUID());
    users.saveAndFlush(agent);
    UUID agentId = agent.getId();

    entityManager.clear();
    User reloaded = users.findById(agentId).orElseThrow();

    assertThat(reloaded).isInstanceOf(Agent.class);
    assertThat(reloaded.getRole()).isEqualTo(Role.AGENT);
    assertThat(((Agent) reloaded).getAgentCode()).isEqualTo(agent.getAgentCode());
    assertThat(((Agent) reloaded).getCommissionRate()).isEqualByComparingTo("0.40");
  }

  @Test
  void adminRoundTripsWithAdminFields() {
    Admin admin = new Admin();
    prepare(admin, "admin");
    admin.setAdminLevel("FULL");
    users.saveAndFlush(admin);
    UUID adminId = admin.getId();

    entityManager.clear();
    User reloaded = users.findById(adminId).orElseThrow();

    assertThat(reloaded).isInstanceOf(Admin.class);
    assertThat(reloaded.getRole()).isEqualTo(Role.ADMIN);
    assertThat(((Admin) reloaded).getAdminLevel()).isEqualTo("FULL");
  }

  @Test
  void supportEmployeeRoundTripsWithDepartment() {
    SupportEmployee support = new SupportEmployee();
    prepare(support, "support");
    support.setDepartment("Customer Care");
    users.saveAndFlush(support);
    UUID supportId = support.getId();

    entityManager.clear();
    User reloaded = users.findById(supportId).orElseThrow();

    assertThat(reloaded).isInstanceOf(SupportEmployee.class);
    assertThat(reloaded.getRole()).isEqualTo(Role.SUPPORT);
    assertThat(((SupportEmployee) reloaded).getDepartment()).isEqualTo("Customer Care");
  }

  private void prepare(User user, String type) {
    String suffix = UUID.randomUUID().toString();
    user.setFullName("Test " + type);
    user.setPhoneNumber("01" + suffix.replace("-", ""));
    user.setEmail(type + "-" + suffix + "@example.test");
    user.setPasswordHash("test-password-hash");
  }
}
