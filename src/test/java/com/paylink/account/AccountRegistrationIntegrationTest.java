package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class AccountRegistrationIntegrationTest extends AbstractAccountIntegrationTest {

  @Test
  void registerCreatesCustomerWithEncodedPasswordAndWallet() throws Exception {
    String phoneNumber = uniquePhoneNumber();
    String password = "Strong-password-123";

    MvcResult result =
        mvc.perform(
                post("/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(registerBody(phoneNumber, password)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.fullName").value("Test Customer"))
            .andExpect(jsonPath("$.role").value("CUSTOMER"))
            .andExpect(jsonPath("$.verificationLevel").value("BASIC"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist())
            .andReturn();

    JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
    User savedUser = users.findByPhoneNumber(phoneNumber).orElseThrow();

    assertThat(response.get("id").asText()).isEqualTo(savedUser.getId().toString());
    assertThat(savedUser).isInstanceOf(Customer.class);
    assertThat(savedUser.getRole()).isEqualTo(Role.CUSTOMER);
    assertThat(savedUser.getVerificationLevel()).isEqualTo(VerificationLevel.BASIC);
    assertThat(savedUser.getPasswordHash()).isNotEqualTo(password);
    assertThat(passwordEncoder.matches(password, savedUser.getPasswordHash())).isTrue();
    assertThat(wallets.findByUser_Id(savedUser.getId())).isPresent();
  }

  @Test
  void duplicatePhoneReturnsConflict() throws Exception {
    String phoneNumber = uniquePhoneNumber();
    String request = registerBody(phoneNumber, "Strong-password-123");

    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
        .andExpect(status().isCreated());

    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.error")
                .value("An account with phone number " + phoneNumber + " already exists"));
  }

  @Test
  void duplicateEmailReturnsConflict() throws Exception {
    String email = uniquePhoneNumber() + "@example.test";
    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(uniquePhoneNumber(), email, "Strong-password-123")))
        .andExpect(status().isCreated());

    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(uniquePhoneNumber(), email, "Strong-password-123")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("An account with email " + email + " already exists"));
  }

  @Test
  void agentRegistrationCreatesAgentAndWallet() throws Exception {
    String phoneNumber = uniquePhoneNumber();
    String agentCode = "AG-" + UUID.randomUUID();

    MvcResult result =
        mvc.perform(
                post("/auth/register/agent")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(agentRegisterBody(phoneNumber, agentCode)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value("AGENT"))
            .andExpect(jsonPath("$.verificationLevel").value("BASIC"))
            .andReturn();

    JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
    Agent savedAgent = (Agent) users.findByPhoneNumber(phoneNumber).orElseThrow();

    assertThat(response.get("id").asText()).isEqualTo(savedAgent.getId().toString());
    assertThat(savedAgent.getAgentCode()).isEqualTo(agentCode);
    assertThat(savedAgent.getCommissionRate()).isEqualByComparingTo("0.40");
    assertThat(wallets.findByUser_Id(savedAgent.getId())).isPresent();
    assertThat(agents.findById(savedAgent.getId())).isPresent();
  }

  @Test
  void duplicateAgentCodeReturnsConflict() throws Exception {
    String agentCode = "AG-" + UUID.randomUUID();
    mvc.perform(
            post("/auth/register/agent")
                .contentType(MediaType.APPLICATION_JSON)
                .content(agentRegisterBody(uniquePhoneNumber(), agentCode)))
        .andExpect(status().isCreated());

    mvc.perform(
            post("/auth/register/agent")
                .contentType(MediaType.APPLICATION_JSON)
                .content(agentRegisterBody(uniquePhoneNumber(), agentCode)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value("Agent code " + agentCode + " already exists"));
  }
}
