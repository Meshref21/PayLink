package com.paylink.catalog;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.CreateBillerRequest;
import com.paylink.catalog.dto.CreateServiceRequest;
import com.paylink.catalog.dto.InputFieldResponse;
import com.paylink.config.SecurityConfig;
import com.paylink.exceptions.CatalogNotFoundException;
import com.paylink.exceptions.DuplicateBillerCodeException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({BillerAdminController.class, BillerController.class})
@Import({SecurityConfig.class, BillerMapper.class})
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class BillerCatalogControllerTest {

  private static final UUID ADMIN_ID = UUID.randomUUID();
  private static final UUID CUSTOMER_ID = UUID.randomUUID();

  @Autowired private MockMvc mvc;

  @MockBean private BillerAdminService adminService;
  @MockBean private BillerCatalogService catalogService;

  @Test
  void adminCreatesBillerReturns201() throws Exception {
    UUID billerId = UUID.randomUUID();
    when(adminService.createBiller(any(CreateBillerRequest.class), eq("admin:" + ADMIN_ID)))
        .thenReturn(new BillerResponse(billerId, "GasCo", "GASCO", true));

    mvc.perform(
            post("/api/admin/billers")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"GasCo\",\"code\":\"GASCO\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(billerId.toString()))
        .andExpect(jsonPath("$.name").value("GasCo"))
        .andExpect(jsonPath("$.code").value("GASCO"))
        .andExpect(jsonPath("$.active").value(true));
  }

  @Test
  void customerCallingAdminEndpointReturns403() throws Exception {
    mvc.perform(
            post("/api/admin/billers")
                .with(customerJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"GasCo\",\"code\":\"GASCO\"}"))
        .andExpect(status().isForbidden());

    verify(adminService, never()).createBiller(any(), any());
  }

  @Test
  void duplicateCodeReturns409() throws Exception {
    when(adminService.createBiller(any(CreateBillerRequest.class), any()))
        .thenThrow(new DuplicateBillerCodeException("Biller code already exists: GASCO"));

    mvc.perform(
            post("/api/admin/billers")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"GasCo\",\"code\":\"GASCO\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void blankNameOrNegativeAmountReturns400() throws Exception {
    mvc.perform(
            post("/api/admin/billers")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"code\":\"GASCO\"}"))
        .andExpect(status().isBadRequest());

    mvc.perform(
            post("/api/admin/billers/" + UUID.randomUUID() + "/services")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"GAS\",\"minAmount\":\"-1.00\",\"maxAmount\":\"10.00\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void minGreaterThanMaxReturns400() throws Exception {
    UUID billerId = UUID.randomUUID();
    when(adminService.addService(eq(billerId), any(CreateServiceRequest.class), any()))
        .thenThrow(new IllegalArgumentException("minAmount must not exceed maxAmount"));

    mvc.perform(
            post("/api/admin/billers/" + billerId + "/services")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"GAS\",\"minAmount\":\"50.00\",\"maxAmount\":\"10.00\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void missingBillerReturns404() throws Exception {
    UUID billerId = UUID.randomUUID();
    when(adminService.disableBiller(eq(billerId), any()))
        .thenThrow(new CatalogNotFoundException("Biller not found: " + billerId));

    mvc.perform(patch("/api/admin/billers/" + billerId + "/disable").with(adminJwt()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").exists());
  }

  @Test
  void customerListsActiveBillersAndServicesWithInputFields() throws Exception {
    Biller electro = new Biller("ElectroCo", "ELECTROCO");
    BillerService svc =
        new BillerService(
            electro, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("10000.00"));
    InputField meter = new InputField(svc, "meterNumber", "TEXT", true, "^[0-9]{8,12}$");

    when(catalogService.listActiveBillers()).thenReturn(List.of(electro));
    when(catalogService.requireActiveById(electro.getId())).thenReturn(electro);
    when(catalogService.servicesOf(electro.getId())).thenReturn(List.of(svc));
    when(catalogService.requiredFieldsOf(svc.getId())).thenReturn(List.of(meter));

    mvc.perform(get("/api/billers").with(customerJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].code").value("ELECTROCO"))
        .andExpect(jsonPath("$[0].active").value(true));

    mvc.perform(get("/api/billers/" + electro.getId() + "/services").with(customerJwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].type").value("ELECTRICITY"))
        .andExpect(jsonPath("$[0].minAmount").value(5.0))
        .andExpect(jsonPath("$[0].inputFields[0].name").value("meterNumber"));
  }

  @Test
  void adminCanUpdateServiceInputFields() throws Exception {
    UUID serviceId = UUID.randomUUID();
    UUID fieldId = UUID.randomUUID();
    when(adminService.updateInputFields(eq(serviceId), any(), any()))
        .thenReturn(
            List.of(new InputFieldResponse(fieldId, "meterNumber", "TEXT", true, "^[0-9]{8}$")));

    mvc.perform(
            put("/api/admin/services/" + serviceId + "/input-fields")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "[{\"name\":\"meterNumber\",\"type\":\"TEXT\",\"required\":true,\"validationPattern\":\"^[0-9]{8}$\"}]"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("meterNumber"));
  }

  private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor adminJwt() {
    return jwt()
        .jwt(token -> token.subject(ADMIN_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
  }

  private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor customerJwt() {
    return jwt()
        .jwt(token -> token.subject(CUSTOMER_ID.toString()))
        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
  }
}
