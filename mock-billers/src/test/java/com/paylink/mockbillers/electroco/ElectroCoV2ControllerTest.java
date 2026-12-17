package com.paylink.mockbillers.electroco;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "mock.electroco.hmac-secret=test-secret")
class ElectroCoV2ControllerTest {
    private static final String SECRET = "test-secret";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ElectroCoBillStore store;

    @BeforeEach
    void resetState() throws Exception {
        store.reset();
        mockMvc.perform(put("/admin/faults/electroco")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"HEALTHY\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void signedInquiryReturnsV2FieldsAndPiasters() throws Exception {
        mockMvc.perform(signedGet("/api/electroco/v2/bills/EL-1007"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meterId").value("EL-1007"))
                .andExpect(jsonPath("$.accountName").value("Mohamed Meshref"))
                .andExpect(jsonPath("$.amountPiasters").value(30000))
                .andExpect(jsonPath("$.currencyCode").value("EGP"))
                .andExpect(jsonPath("$.billStatus").value("UNPAID"));
    }

    @Test
    void missingSignatureReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/electroco/v2/bills/EL-1007"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_SIGNATURE"));
    }

    @Test
    void wrongSignatureReturnsUnauthorized() throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        mockMvc.perform(get("/api/electroco/v2/bills/EL-1007")
                .header(ElectroCoRequestSigner.TIMESTAMP_HEADER, Long.toString(timestamp))
                .header(ElectroCoRequestSigner.SIGNATURE_HEADER,
                        ElectroCoRequestSigner.sign(
                                "GET", "/api/electroco/v2/bills/EL-1007",
                                timestamp, "", "wrong-secret")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_SIGNATURE"));
    }

    @Test
    void staleSignatureReturnsUnauthorized() throws Exception {
        long timestamp = Instant.now().getEpochSecond() - 1000;
        mockMvc.perform(get("/api/electroco/v2/bills/EL-1007")
                .header(ElectroCoRequestSigner.TIMESTAMP_HEADER, Long.toString(timestamp))
                .header(ElectroCoRequestSigner.SIGNATURE_HEADER,
                        ElectroCoRequestSigner.sign(
                                "GET", "/api/electroco/v2/bills/EL-1007",
                                timestamp, "", SECRET)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_SIGNATURE"));
    }

    @Test
    void signedPaymentConfirmsAndMarksBillPaid() throws Exception {
        String reference = "V2-PAY-" + UUID.randomUUID();
        // store.reset() gives EL-1006 an amountDue of 540.75 EGP.
        String body = "{\"meterId\":\"EL-1006\",\"paymentReference\":\""
                + reference + "\",\"amountPiasters\":54075}";

        mockMvc.perform(signedPost("/api/electroco/v2/payments", body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentReference").value(reference))
                .andExpect(jsonPath("$.billerTransactionId").isString());

        mockMvc.perform(signedGet("/api/electroco/v2/bills/EL-1006"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountPiasters").value(0))
                .andExpect(jsonPath("$.billStatus").value("PAID"));
    }

    @Test
    void refuseFaultReturnsUnprocessableEntity() throws Exception {
        mockMvc.perform(put("/admin/faults/electroco")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"REFUSE\"}"))
                .andExpect(status().isOk());

        String body = "{\"meterId\":\"EL-1006\",\"paymentReference\":\"V2-REFUSE\","
                + "\"amountPiasters\":54075}";
        mockMvc.perform(signedPost("/api/electroco/v2/payments", body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("BILLER_REFUSED"))
                .andExpect(jsonPath("$.message").value("Payment refused by ElectroCo"));
    }

    private static MockHttpServletRequestBuilder signedGet(String path) {
        long timestamp = Instant.now().getEpochSecond();
        return get(path)
                .header(ElectroCoRequestSigner.TIMESTAMP_HEADER, Long.toString(timestamp))
                .header(ElectroCoRequestSigner.SIGNATURE_HEADER,
                        ElectroCoRequestSigner.sign("GET", path, timestamp, "", SECRET));
    }

    private static MockHttpServletRequestBuilder signedPost(String path, String body) {
        long timestamp = Instant.now().getEpochSecond();
        return post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header(ElectroCoRequestSigner.TIMESTAMP_HEADER, Long.toString(timestamp))
                .header(ElectroCoRequestSigner.SIGNATURE_HEADER,
                        ElectroCoRequestSigner.sign("POST", path, timestamp, body, SECRET));
    }
}
