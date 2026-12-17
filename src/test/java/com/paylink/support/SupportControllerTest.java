package com.paylink.support;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.account.AccountStatus;
import com.paylink.config.SecurityConfig;
import com.paylink.support.dto.AccountStatusResponse;
import com.paylink.support.dto.PaymentHistoryResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SupportController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class SupportControllerTest {

  @Autowired private MockMvc mvc;

  @MockBean private SupportService supportService;

  private UUID supportId;
  private UUID accountId;

  @BeforeEach
  void setUp() {
    supportId = UUID.randomUUID();
    accountId = UUID.randomUUID();
  }

  @Test
  void supportCanSearchPaymentByReference() throws Exception {
    when(supportService.paymentHistory(supportId, "PAY-123"))
        .thenReturn(new PaymentHistoryResponse(null, List.of()));

    mvc.perform(
            get("/api/support/payments/PAY-123")
                .with(supportJwt(supportId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.history").isArray());

    verify(supportService).paymentHistory(supportId, "PAY-123");
  }

  @Test
  void supportCanBlockAccountWithAReason() throws Exception {
    when(supportService.block(supportId, accountId, "customer request"))
        .thenReturn(new AccountStatusResponse(accountId, AccountStatus.BLOCKED));

    mvc.perform(
            post("/api/support/accounts/{accountId}/block", accountId)
                .with(supportJwt(supportId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"customer request\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accountId").value(accountId.toString()))
        .andExpect(jsonPath("$.status").value("BLOCKED"));
  }

  @Test
  void supportCannotBlockWithoutAReason() throws Exception {
    mvc.perform(
            post("/api/support/accounts/{accountId}/block", accountId)
                .with(supportJwt(supportId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"   \"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void unauthenticatedAndWrongRoleCannotSearchPayments() throws Exception {
    mvc.perform(get("/api/support/payments/PAY-123")).andExpect(status().isUnauthorized());
    mvc.perform(
            get("/api/support/payments/PAY-123")
                .with(
                    jwt()
                        .jwt(token -> token.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
        .andExpect(status().isForbidden());
  }

  private static org.springframework.test.web.servlet.request.RequestPostProcessor supportJwt(
      UUID supportId) {
    return jwt()
        .jwt(token -> token.subject(supportId.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_SUPPORT"));
  }
}
