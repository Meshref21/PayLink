package com.paylink.catalog;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.config.SecurityConfig;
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

@WebMvcTest(BillerCatalogController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class BillerCatalogControllerTest {

    @Autowired private MockMvc mvc;
    @MockBean private BillerCatalogService catalog;

    @Test
    void customerSeesActiveBillersServicesAndInputFields() throws Exception {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");
        BillerService service = new BillerService(
                biller, "ELECTRICITY", new java.math.BigDecimal("5.00"),
                new java.math.BigDecimal("10000.00"));
        InputField field = new InputField(service, "meterNumber", "TEXT", true, "^[0-9]{8,12}$");
        when(catalog.listActiveBillers()).thenReturn(List.of(biller));
        when(catalog.servicesOf(biller.getId())).thenReturn(List.of(service));
        when(catalog.requiredFieldsOf(service.getId())).thenReturn(List.of(field));

        mvc.perform(get("/billers").with(jwt().authorities(
                        new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("ELECTROCO"))
                .andExpect(jsonPath("$[0].services[0].type").value("ELECTRICITY"))
                .andExpect(jsonPath("$[0].services[0].inputFields[0].name").value("meterNumber"))
                .andExpect(jsonPath("$[0].services[0].inputFields[0].required").value(true));
    }

    @Test
    void agentCanSeeActiveBillersAndServices() throws Exception {
        when(catalog.listActiveBillers()).thenReturn(List.of());

        mvc.perform(get("/billers").with(jwt().authorities(
                        new SimpleGrantedAuthority("ROLE_AGENT"))))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanCreateBiller() throws Exception {
        Biller biller = new Biller("New Biller", "NEWBILLER");
        when(catalog.createBiller("New Biller", "NEWBILLER", "admin-id")).thenReturn(biller);
        when(catalog.allServicesOf(biller.getId())).thenReturn(List.of());

        mvc.perform(post("/admin/billers")
                        .with(jwt().jwt(token -> token.subject("admin-id"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Biller\",\"code\":\"NEWBILLER\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("New Biller"))
                .andExpect(jsonPath("$.active").value(true));

        verify(catalog).createBiller("New Biller", "NEWBILLER", "admin-id");
    }

    @Test
    void nonAdminCannotCreateBiller() throws Exception {
        mvc.perform(post("/admin/billers")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"New Biller\",\"code\":\"NEWBILLER\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCannotSeeAdminCatalogIncludingDisabledBillers() throws Exception {
        mvc.perform(get("/admin/billers")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerEndpointRequiresCustomerRole() throws Exception {
        mvc.perform(get("/billers")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateServiceWithRequiredFields() throws Exception {
        UUID billerId = UUID.randomUUID();
        Biller biller = new Biller("ElectroCo", "ELECTROCO");
        BillerService service = new BillerService(
                biller, "ELECTRICITY", new java.math.BigDecimal("5.00"),
                new java.math.BigDecimal("10000.00"));
        when(catalog.createService(
                org.mockito.ArgumentMatchers.eq(billerId),
                org.mockito.ArgumentMatchers.eq("ELECTRICITY"),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.eq("admin-id")))
                .thenReturn(service);
        when(catalog.requiredFieldsOf(service.getId())).thenReturn(List.of(
                new InputField(service, "meterNumber", "TEXT", true, null)));

        mvc.perform(post("/admin/billers/" + billerId + "/services")
                        .with(jwt().jwt(token -> token.subject("admin-id"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ELECTRICITY\",\"minAmount\":5,\"maxAmount\":10000,"
                                + "\"inputFields\":[{\"name\":\"meterNumber\",\"type\":\"TEXT\","
                                + "\"required\":true}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inputFields[0].name").value("meterNumber"))
                .andExpect(jsonPath("$.inputFields[0].required").value(true));
    }
}
