package com.paylink;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.config.SecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Admin endpoints for FR-24 runtime configuration. Admins allowed, customers refused. */
@WebMvcTest(AdminConfigController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class AdminConfigControllerTest {

  @Autowired private MockMvc mvc;

  @MockBean private ConfigAdminService configAdminService;

  @Test
  void adminListsAllSettings() throws Exception {
    when(configAdminService.listAll()).thenReturn(List.of(
        new ConfigAdminService.ConfigSettingView("fee.fixed.amount", "2.50", "Fixed fee"),
        new ConfigAdminService.ConfigSettingView("limit.daily.basic", "5000.00", "Daily basic")));

    mvc.perform(get("/api/admin/config").with(jwt().jwt(j -> j.subject("1"))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].key").value("fee.fixed.amount"))
        .andExpect(jsonPath("$[1].value").value("5000.00"));
  }

  @Test
  void adminUpdatesOneSetting() throws Exception {
    when(configAdminService.update("limit.daily.basic", "6000.00", "admin:1"))
        .thenReturn(new ConfigAdminService.ConfigSettingView(
            "limit.daily.basic", "6000.00", "Daily basic"));

    mvc.perform(put("/api/admin/config/{key}", "limit.daily.basic")
            .with(jwt().jwt(j -> j.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"value\":\"6000.00\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.key").value("limit.daily.basic"))
        .andExpect(jsonPath("$.value").value("6000.00"));
  }

  @Test
  void blankValueIsRejected() throws Exception {
    mvc.perform(put("/api/admin/config/{key}", "limit.daily.basic")
            .with(jwt().jwt(j -> j.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"value\":\"  \"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void customerCannotEditConfiguration() throws Exception {
    mvc.perform(get("/api/admin/config").with(jwt().jwt(j -> j.subject("2"))
            .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
        .andExpect(status().isForbidden());
  }
}
