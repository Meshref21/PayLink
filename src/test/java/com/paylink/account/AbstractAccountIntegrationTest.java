package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.wallet.WalletRepository;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(
    properties = {
      "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
      "staff.admin-phone=01999999991",
      "staff.admin-password=Admin-test-password-123",
      "staff.support-phone=01999999992",
      "staff.support-password=Support-test-password-123"
    })
abstract class AbstractAccountIntegrationTest {

  @Container
  @ServiceConnection
  static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

  @Autowired protected MockMvc mvc;
  @Autowired protected ObjectMapper objectMapper;
  @Autowired protected UserRepository users;
  @Autowired protected AgentRepository agents;
  @Autowired protected AdminRepository admins;
  @Autowired protected SupportEmployeeRepository supportEmployees;
  @Autowired protected StaffSeeder staffSeeder;
  @Autowired protected WalletRepository wallets;
  @Autowired protected PasswordEncoder passwordEncoder;
  @Autowired protected JwtDecoder jwtDecoder;

  protected String registerBody(String phoneNumber, String password) {
    return registerBody(phoneNumber, phoneNumber + "@example.test", password);
  }

  protected String registerBody(String phoneNumber, String email, String password) {
    return """
        {
          "fullName": "Test Customer",
          "phoneNumber": "%s",
          "email": "%s",
          "password": "%s"
        }
        """
        .formatted(phoneNumber, email, password);
  }

  protected String agentRegisterBody(String phoneNumber, String agentCode) {
    return agentRegisterBody(phoneNumber, agentCode, "Agent-password-123");
  }

  protected String agentRegisterBody(String phoneNumber, String agentCode, String password) {
    return """
        {
          "fullName": "Test Agent",
          "phoneNumber": "%s",
          "email": "%s@example.test",
          "password": "%s",
          "agentCode": "%s"
        }
        """
        .formatted(phoneNumber, phoneNumber, password, agentCode);
  }

  protected String loginBody(String phoneNumber, String password) {
    return """
        {
          "phoneNumber": "%s",
          "password": "%s"
        }
        """
        .formatted(phoneNumber, password);
  }

  protected String uniquePhoneNumber() {
    return "09" + UUID.randomUUID().toString().replaceAll("\\D", "");
  }

  protected void assertLoginSucceeds(String phoneNumber, String password, String expectedRole)
      throws Exception {
    MvcResult result =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(phoneNumber, password)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value(expectedRole))
            .andReturn();

    JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
    assertThat(jwtDecoder.decode(response.get("token").asText()).getSubject())
        .isEqualTo(response.get("userId").asText());
  }
}
