package com.paylink.mockbillers.aquaco;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "paylink.mock.aquaco.delay-min-ms=0",
        "paylink.mock.aquaco.delay-max-ms=0",
        "mock-billers.slow-delay-ms=0",
        "mock-billers.timeout-delay-ms=0"
})
@AutoConfigureMockMvc
class AquaCoControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void setHealthyFaultModes() throws Exception {
        setFaultMode("aquaco", "HEALTHY");
        setFaultMode("electroco", "HEALTHY");
    }

    @Test
    void inquiryReturnsXmlForKnownAccount() throws Exception {
        mockMvc.perform(post("/aquaco/inquiry")
                .contentType(MediaType.APPLICATION_XML)
                .accept(MediaType.APPLICATION_XML)
                .content("<AquaCoInquiryRequest><accountNumber>200001</accountNumber>"
                        + "</AquaCoInquiryRequest>"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<amountDue>180.00</amountDue>")));
    }

    @Test
    void unknownAccountReturnsAquaCoXmlError() throws Exception {
        mockMvc.perform(post("/aquaco/inquiry")
                .contentType(MediaType.APPLICATION_XML)
                .accept(MediaType.APPLICATION_XML)
                .content("<AquaCoInquiryRequest><accountNumber>999999</accountNumber>"
                        + "</AquaCoInquiryRequest>"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<errorCode>AQUACO_ACCOUNT_NOT_FOUND</errorCode>")));
    }

    @Test
    void partialPaymentReducesTheRemainingDue() throws Exception {
        mockMvc.perform(post("/aquaco/pay")
                .contentType(MediaType.APPLICATION_XML)
                .accept(MediaType.APPLICATION_XML)
                .content("<AquaCoPaymentRequest><accountNumber>200002</accountNumber>"
                        + "<amount>100.00</amount></AquaCoPaymentRequest>"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<amountDue>225.50</amountDue>")));
    }

    @Test
    void amountAboveBillReturnsAquaCoXmlError() throws Exception {
        mockMvc.perform(post("/aquaco/pay")
                .contentType(MediaType.APPLICATION_XML)
                .accept(MediaType.APPLICATION_XML)
                .content("<AquaCoPaymentRequest><accountNumber>200003</accountNumber>"
                        + "<amount>100.00</amount></AquaCoPaymentRequest>"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<errorCode>AQUACO_AMOUNT_EXCEEDS_BILL</errorCode>")));
    }

    @Test
    void faultModesCanBeSetIndependentlyPerBiller() throws Exception {
        setFaultMode("aquaco", "REFUSE");

        mockMvc.perform(post("/aquaco/pay")
                .contentType(MediaType.APPLICATION_XML)
                .accept(MediaType.APPLICATION_XML)
                .content("<AquaCoPaymentRequest><accountNumber>200001</accountNumber>"
                        + "<amount>10.00</amount></AquaCoPaymentRequest>"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<errorCode>AQUACO_PAYMENT_REFUSED</errorCode>")));

        mockMvc.perform(put("/admin/faults/electroco")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"HEALTHY\"}"))
                .andExpect(status().isOk());
    }

    private void setFaultMode(String biller, String mode) throws Exception {
        mockMvc.perform(put("/admin/faults/" + biller)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"" + mode + "\"}"))
                .andExpect(status().isOk());
    }
}
