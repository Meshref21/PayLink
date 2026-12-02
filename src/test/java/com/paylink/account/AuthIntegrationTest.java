package com.paylink.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** End-to-end auth flow on H2: register → login → use the JWT (design §5). */
@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

  @Autowired
  private MockMvc mvc;

  private String registerAndLogin() throws Exception {
    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"fullName\":\"Sara\",\"phoneNumber\":\"0101112222\","
                        + "\"email\":\"sara@mail.com\",\"password\":\"secret123\"}"))
        .andExpect(status().isCreated());
    String body =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"phoneNumber\":\"0101112222\",\"password\":\"secret123\"}"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return com.jayway.jsonpath.JsonPath.read(body, "$.token");
  }

  @Test
  void registerLoginAndCallWalletWithBearerToken() throws Exception {
    String token = registerAndLogin();

    mvc.perform(get("/wallet/balance").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(0.0))
        .andExpect(jsonPath("$.held").value(0.0));
  }

  @Test
  void duplicatePhoneRegistrationReturnsConflictWithClearError() throws Exception {
    String request =
        "{\"fullName\":\"Sara\",\"phoneNumber\":\"0101112233\","
            + "\"email\":\"sara-duplicate@mail.com\",\"password\":\"secret123\"}";

    mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(request))
        .andExpect(status().isCreated());

    mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(request))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").value(
            "An account with phone number 0101112233 already exists"));
  }

  @Test
  void wrongPasswordLoginReturnsUnauthorizedWithClearError() throws Exception {
    mvc.perform(
            post("/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"fullName\":\"Sara\",\"phoneNumber\":\"0101112244\","
                        + "\"email\":\"sara-login@mail.com\",\"password\":\"secret123\"}"))
        .andExpect(status().isCreated());

    mvc.perform(
            post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phoneNumber\":\"0101112244\",\"password\":\"wrong-password\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Unknown phone number or wrong password"));
  }

  @Test
  void missingTokenIsUnauthorized() throws Exception {
    mvc.perform(get("/wallet/balance")).andExpect(status().isUnauthorized());
  }

  @Test
  void tamperedTokenIsUnauthorized() throws Exception {
    mvc.perform(get("/wallet/balance").header("Authorization", "Bearer not-a-real-jwt"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void agentRegistrationEndsOwningWallet() throws Exception {
    mvc.perform(
            post("/auth/register/agent")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"fullName\":\"Kiosk\",\"phoneNumber\":\"0103334444\","
                        + "\"email\":\"kiosk@mail.com\",\"password\":\"secret123\","
                        + "\"agentCode\":\"AG-100\"}"))
        .andExpect(status().isCreated());
    String body =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"phoneNumber\":\"0103334444\",\"password\":\"secret123\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");

    mvc.perform(get("/wallet/balance").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());
  }

  @Test
  void staffLoginGetsForbiddenOnWalletEndpoints() throws Exception {
    String body =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"phoneNumber\":\"01000000000\","
                            + "\"password\":\"ChangeMe-Admin-2026\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");

    mvc.perform(get("/wallet/balance").header("Authorization", "Bearer " + token))
        .andExpect(status().isForbidden());
  }
}
