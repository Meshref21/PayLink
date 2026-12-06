package com.paylink.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.audit.AuditLog;
import com.paylink.audit.AuditLogRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Transactional
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class BillerCatalogIntegrationTest {

  @Container
  @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

  private static final UUID ADMIN_ID = UUID.randomUUID();
  private static final UUID CUSTOMER_ID = UUID.randomUUID();

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private AuditLogRepository auditLogs;

  @Test
  void adminCreatesBillerAndAuditRowIsWritten() throws Exception {
    MvcResult result =
        mvc.perform(
                post("/api/admin/billers")
                    .with(adminJwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"GasCo\",\"code\":\"GASCO\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value("GASCO"))
            .andReturn();

    String id = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    List<AuditLog> history =
        auditLogs.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("BILLER", id);
    assertThat(history).hasSize(1);
    assertThat(history.get(0).getAction()).isEqualTo("BILLER_CREATED");
    assertThat(history.get(0).getWho()).isEqualTo("admin:" + ADMIN_ID);
  }

  @Test
  void customerCallsAdminEndpointGets403() throws Exception {
    mvc.perform(
            post("/api/admin/billers")
                .with(customerJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"GasCo\",\"code\":\"GASCO\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void duplicateBillerCodeReturns409() throws Exception {
    mvc.perform(
            post("/api/admin/billers")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Electro Dup\",\"code\":\"ELECTROCO\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void minGreaterThanMaxReturns400() throws Exception {
    UUID electroId = UUID.fromString("10000000-0000-0000-0000-000000000001");
    mvc.perform(
            post("/api/admin/billers/" + electroId + "/services")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"SOLAR\",\"minAmount\":\"500.00\",\"maxAmount\":\"10.00\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void adminDisablesBillerRemovesItFromCustomerListAndLogsAudit() throws Exception {
    MvcResult created =
        mvc.perform(
                post("/api/admin/billers")
                    .with(adminJwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"SolarCo\",\"code\":\"SOLARCO\"}"))
            .andExpect(status().isCreated())
            .andReturn();

    String billerId =
        objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

    mvc.perform(patch("/api/admin/billers/" + billerId + "/disable").with(adminJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));

    MvcResult listResult =
        mvc.perform(get("/api/billers").with(customerJwt()))
            .andExpect(status().isOk())
            .andReturn();
    JsonNode billersJson = objectMapper.readTree(listResult.getResponse().getContentAsString());
    assertThat(billersJson).noneMatch(node -> node.get("code").asText().equals("SOLARCO"));

    mvc.perform(get("/api/billers/" + billerId + "/services").with(customerJwt()))
        .andExpect(status().isNotFound());

    List<AuditLog> history =
        auditLogs.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("BILLER", billerId);
    assertThat(history).extracting(AuditLog::getAction)
        .containsExactly("BILLER_CREATED", "BILLER_DISABLED");
  }

  @Test
  void everyServiceAndInputFieldAdminChangeWritesAuditRow() throws Exception {
    UUID electroId = UUID.fromString("10000000-0000-0000-0000-000000000001");

    MvcResult createdSvc =
        mvc.perform(
                post("/api/admin/billers/" + electroId + "/services")
                    .with(adminJwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"SOLAR\",\"minAmount\":\"10.00\",\"maxAmount\":\"500.00\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String serviceId =
        objectMapper.readTree(createdSvc.getResponse().getContentAsString()).get("id").asText();

    mvc.perform(
            put("/api/admin/services/" + serviceId)
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"SOLAR_PRO\",\"minAmount\":\"20.00\",\"maxAmount\":\"600.00\"}"))
        .andExpect(status().isOk());

    mvc.perform(
            put("/api/admin/services/" + serviceId + "/input-fields")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"name\":\"panelId\",\"type\":\"TEXT\",\"required\":true,\"validationPattern\":\"^[0-9]{6}$\"}]"))
        .andExpect(status().isOk());

    mvc.perform(patch("/api/admin/services/" + serviceId + "/disable").with(adminJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));

    mvc.perform(patch("/api/admin/services/" + serviceId + "/enable").with(adminJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true));

    List<AuditLog> history =
        auditLogs.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("BILLER_SERVICE", serviceId);
    assertThat(history).extracting(AuditLog::getAction)
        .containsExactly(
            "BILLER_SERVICE_CREATED",
            "BILLER_SERVICE_UPDATED",
            "INPUT_FIELDS_UPDATED",
            "BILLER_SERVICE_DISABLED",
            "BILLER_SERVICE_ENABLED");
    assertThat(history.get(4).getWho()).isEqualTo("admin:" + ADMIN_ID);
  }

  @Test
  void disabledServiceIsHiddenFromCustomersUntilReEnabled() throws Exception {
    UUID electroId = UUID.fromString("10000000-0000-0000-0000-000000000001");
    MvcResult created =
        mvc.perform(
                post("/api/admin/billers/" + electroId + "/services")
                    .with(adminJwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"SOLAR\",\"minAmount\":\"10.00\",\"maxAmount\":\"500.00\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    String serviceId =
        objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

    mvc.perform(patch("/api/admin/services/" + serviceId + "/disable").with(adminJwt()))
        .andExpect(status().isOk());
    assertThat(customerServiceIds(electroId)).doesNotContain(serviceId);

    mvc.perform(patch("/api/admin/services/" + serviceId + "/enable").with(adminJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(true));
    assertThat(customerServiceIds(electroId)).contains(serviceId);
  }

  @Test
  void customerCannotEnableService() throws Exception {
    mvc.perform(patch("/api/admin/services/" + UUID.randomUUID() + "/enable").with(customerJwt()))
        .andExpect(status().isForbidden());
  }

  @Test
  void enablingUnknownServiceReturns404() throws Exception {
    mvc.perform(patch("/api/admin/services/" + UUID.randomUUID() + "/enable").with(adminJwt()))
        .andExpect(status().isNotFound());
  }

  private List<String> customerServiceIds(UUID billerId) throws Exception {
    MvcResult result =
        mvc.perform(get("/api/billers/" + billerId + "/services").with(customerJwt()))
            .andExpect(status().isOk())
            .andReturn();
    List<String> ids = new ArrayList<>();
    objectMapper
        .readTree(result.getResponse().getContentAsString())
        .forEach(node -> ids.add(node.get("id").asText()));
    return ids;
  }

  private static JwtRequestPostProcessor adminJwt() {
    return jwt()
        .jwt(token -> token.subject(ADMIN_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private static JwtRequestPostProcessor customerJwt() {
    return jwt()
        .jwt(token -> token.subject(CUSTOMER_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
  }
}