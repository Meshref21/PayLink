package com.paylink.mockbillers.electroco;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class ElectroCoControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void resetFault() throws Exception {
        mockMvc.perform(put("/admin/faults/electroco")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"HEALTHY\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void healthyInquiryReturnsBill() throws Exception {
        mockMvc.perform(get("/api/electroco/bills/EL-1001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meterNumber").value("EL-1001"))
                .andExpect(jsonPath("$.customerName").value("Ahmed Hassan"))
                .andExpect(jsonPath("$.amountDue").value(250.50))
                .andExpect(jsonPath("$.currency").value("EGP"))
                .andExpect(jsonPath("$.status").value("UNPAID"));
    }

    @Test
    void unknownMeterReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/electroco/bills/EL-9999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void healthyPaymentConfirmsAndMarksBillPaid() throws Exception {
        mockMvc.perform(post("/api/electroco/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"meterNumber\":\"EL-1001\",\"referenceId\":\"PAY-1001\",\"amount\":250.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.referenceId").value("PAY-1001"))
                .andExpect(jsonPath("$.transactionId").isString());

        mockMvc.perform(get("/api/electroco/bills/EL-1001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountDue").value(0.00))
                .andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    void refuseFaultReturnsUnprocessableEntity() throws Exception {
        mockMvc.perform(put("/admin/faults/electroco")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"REFUSE\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/electroco/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"meterNumber\":\"EL-1001\",\"referenceId\":\"PAY-REFUSE\",\"amount\":250.50}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("BILLER_REFUSED"))
                .andExpect(jsonPath("$.message").value("Payment refused by ElectroCo"));
    }

    @Test
    void duplicateReferenceReturnsExactSameResponse() throws Exception {
        String body = "{\"meterNumber\":\"EL-1001\",\"referenceId\":\"PAY-DUP\",\"amount\":250.50}";

        MvcResult first = mockMvc.perform(post("/api/electroco/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();

        MvcResult second = mockMvc.perform(post("/api/electroco/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();

        org.junit.jupiter.api.Assertions.assertEquals(
                first.getResponse().getContentAsString(),
                second.getResponse().getContentAsString());
        org.junit.jupiter.api.Assertions.assertEquals(
                (String) com.jayway.jsonpath.JsonPath.read(first.getResponse().getContentAsString(), "$.transactionId"),
                (String) com.jayway.jsonpath.JsonPath.read(second.getResponse().getContentAsString(),
                        "$.transactionId"));
    }

    @Test
    void paymentStatusReturnsStoredConfirmationAndNotFoundWhenMissing() throws Exception {
        mockMvc.perform(get("/api/electroco/payments/PAY-MISSING"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/electroco/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"meterNumber\":\"EL-1002\",\"referenceId\":\"PAY-STATUS-1\",\"amount\":120.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/electroco/payments/PAY-STATUS-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.referenceId").value("PAY-STATUS-1"))
                .andExpect(jsonPath("$.transactionId").isString());
    }
}
