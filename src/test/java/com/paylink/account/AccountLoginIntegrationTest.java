package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class AccountLoginIntegrationTest extends AbstractAccountIntegrationTest {

  @Test
  void loginReturnsValidJwtForRegisteredCustomer() throws Exception {
    String phoneNumber = uniquePhoneNumber();
    String password = "Strong-password-123";
    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(phoneNumber, password)))
        .andExpect(status().isCreated());

    MvcResult result =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(loginBody(phoneNumber, password)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andExpect(jsonPath("$.role").value("CUSTOMER"))
            .andExpect(jsonPath("$.verificationLevel").value("BASIC"))
            .andReturn();

    JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
    User savedUser = users.findByPhoneNumber(phoneNumber).orElseThrow();

    assertThat(response.get("userId").asText()).isEqualTo(savedUser.getId().toString());
    assertThat(jwtDecoder.decode(response.get("token").asText()).getSubject())
        .isEqualTo(savedUser.getId().toString());
  }

  @Test
  void wrongPasswordReturnsUnauthorized() throws Exception {
    String phoneNumber = uniquePhoneNumber();
    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody(phoneNumber, "Correct-password-123")))
        .andExpect(status().isCreated());

    mvc.perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(phoneNumber, "Wrong-password-123")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Unknown phone number or wrong password"));
  }

  @Test
  void unknownPhoneReturnsUnauthorized() throws Exception {
    mvc.perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody(uniquePhoneNumber(), "Any-password-123")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Unknown phone number or wrong password"));
  }

  @Test
  void agentAndSeededStaffCanLoginThroughSameEndpoint() throws Exception {
    String agentPhone = uniquePhoneNumber();
    String agentPassword = "Agent-password-123";
    mvc.perform(
            post("/auth/register/agent")
                .contentType(MediaType.APPLICATION_JSON)
                .content(agentRegisterBody(agentPhone, "AG-" + java.util.UUID.randomUUID(), agentPassword)))
        .andExpect(status().isCreated());

    assertLoginSucceeds(agentPhone, agentPassword, "AGENT");
    assertLoginSucceeds("01999999991", "Admin-test-password-123", "ADMIN");
    assertLoginSucceeds("01999999992", "Support-test-password-123", "SUPPORT");
  }
}
