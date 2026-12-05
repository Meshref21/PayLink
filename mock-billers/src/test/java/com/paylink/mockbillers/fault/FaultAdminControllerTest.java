package com.paylink.mockbillers.fault;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(FaultAdminController.class)
class FaultAdminControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private FaultInjector injector;

    @Test
    void getReturnsConfiguredMode() throws Exception {
        org.mockito.Mockito.when(injector.getMode("electric"))
                .thenReturn(FaultMode.REFUSE);

        mockMvc.perform(get("/admin/faults/electric"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("REFUSE"));
    }

    @Test
    void putUpdatesConfiguredMode() throws Exception {
        mockMvc.perform(put("/admin/faults/electric")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"REFUSE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("REFUSE"));

        org.mockito.Mockito.verify(injector).setMode("electric", FaultMode.REFUSE);
    }
}
