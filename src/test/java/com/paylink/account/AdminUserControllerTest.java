package com.paylink.account;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.config.SecurityConfig;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Admin endpoint for FR-2: upgrade to verified. Admins allowed, customers refused. */
@WebMvcTest(AdminUserController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class AdminUserControllerTest {

  @Autowired private MockMvc mvc;

  @MockBean private VerificationUpgradeService upgradeService;

  private UUID userId;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
  }

  @Test
  void adminCanUpgradeACustomer() throws Exception {
    Customer customer = new Customer();
    customer.setVerificationLevel(VerificationLevel.VERIFIED);
    when(upgradeService.upgradeToVerified(userId, "admin:1")).thenReturn(customer);

    mvc.perform(post("/api/admin/users/{id}/verify", userId)
            .with(jwt().jwt(j -> j.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("CUSTOMER"))
        .andExpect(jsonPath("$.verificationLevel").value("VERIFIED"));
  }

  @Test
  void customerCannotUpgradeAccounts() throws Exception {
    mvc.perform(post("/api/admin/users/{id}/verify", userId)
            .with(jwt().jwt(j -> j.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void adminCanLookUpAnAccountByPhone() throws Exception {
    Customer customer = new Customer();
    customer.setFullName("Sara Hassan");
    when(upgradeService.lookupByPhoneNumber("01012345678")).thenReturn(Optional.of(customer));

    mvc.perform(get("/api/admin/users/by-phone/{phone}", "01012345678")
            .with(jwt().jwt(j -> j.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.fullName").value("Sara Hassan"))
        .andExpect(jsonPath("$.role").value("CUSTOMER"))
        .andExpect(jsonPath("$.verificationLevel").value("BASIC"));
  }

  @Test
  void unknownPhoneReturns404() throws Exception {
    when(upgradeService.lookupByPhoneNumber("01999999999")).thenReturn(Optional.empty());

    mvc.perform(get("/api/admin/users/by-phone/{phone}", "01999999999")
            .with(jwt().jwt(j -> j.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isNotFound());
  }
}
