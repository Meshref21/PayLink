package com.paylink.biller.electroco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.shared.money.Money;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestMatcher;
import org.springframework.web.client.RestClient;

class ElectroCoV2AdapterTest {
    private static final String SECRET = "test-secret";

    private ElectroCoV2Adapter adapter;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://mock-billers:8081");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new ElectroCoV2Adapter(builder.build(), new ObjectMapper(), SECRET);
    }

    @Test
    void inquiryUsesV2FieldsAndConvertsPiastersToEgp() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/bills/EL-1001"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(signed("GET", "/api/electroco/v2/bills/EL-1001"))
                .andRespond(withSuccess(
                        """
                                {"meterId":"EL-1001","accountName":"Ahmed Hassan","amountPiasters":25050,"currencyCode":"EGP","billStatus":"UNPAID"}
                                """,
                        MediaType.APPLICATION_JSON));

        BillerResponse response = adapter.inquire(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("UNPAID");
        assertThat(response.reference()).isEqualTo("REF-1001");
        assertThat(response.amountDue()).isEqualTo(Money.egp("250.50"));
        assertThat(response.message()).contains("250.50");
        server.verify();
    }

    @Test
    void paymentSendsV2FieldsInPiastersAndSignsTheBody() {
        String expectedBody = "{\"meterId\":\"EL-1001\",\"paymentReference\":\"REF-1001\","
                + "\"amountPiasters\":25050}";
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/payments"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(expectedBody, true))
                .andExpect(signed("POST", "/api/electroco/v2/payments"))
                .andRespond(withSuccess("""
                        {"billerTransactionId":"EC-V2-123","paymentReference":"REF-1001","paymentStatus":"CONFIRMED"}
                        """, MediaType.APPLICATION_JSON));

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("CONFIRMED");
        assertThat(response.reference()).isEqualTo("REF-1001");
        assertThat(response.billerTransactionId()).isEqualTo("EC-V2-123");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void statusQueryUsesV2PathAndFields() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/payments/REF-1001"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(signed("GET", "/api/electroco/v2/payments/REF-1001"))
                .andRespond(withSuccess("""
                        {"billerTransactionId":"EC-V2-123","paymentReference":"REF-1001","paymentStatus":"CONFIRMED"}
                        """, MediaType.APPLICATION_JSON));

        BillerResponse response = adapter.queryStatus("REF-1001");

        assertThat(response.status()).isEqualTo("CONFIRMED");
        assertThat(response.billerTransactionId()).isEqualTo("EC-V2-123");
        server.verify();
    }

    @Test
    void meterNotFoundMapsToClearNonRetryableFailure() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/bills/EL-9999"))
                .andExpect(signed("GET", "/api/electroco/v2/bills/EL-9999"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        BillerResponse response = adapter.inquire(request("EL-9999", "250.50"));

        assertThat(response.status()).isEqualTo("METER_NOT_FOUND");
        assertThat(response.message()).contains("meter");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void refuseMapsToDeclinedBillerResponse() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/payments"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"BILLER_REFUSED\","
                                + "\"message\":\"Payment refused by ElectroCo\"}"));

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("REFUSED");
        assertThat(response.message()).isEqualTo("Payment refused by ElectroCo");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void serverErrorMapsToUnavailableFailure() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/payments"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("UNAVAILABLE");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void timeoutMapsToTimedOutFailure() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/v2/payments"))
                .andRespond(request -> {
                    throw new java.net.SocketTimeoutException("Read timed out");
                });

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("TIMED_OUT");
        assertThat(response.timedOut()).isTrue();
        server.verify();
    }

    private static RequestMatcher signed(String method, String path) {
        return request -> {
            String timestamp =
                    request.getHeaders().getFirst(ElectroCoRequestSigner.TIMESTAMP_HEADER);
            String signature =
                    request.getHeaders().getFirst(ElectroCoRequestSigner.SIGNATURE_HEADER);
            assertThat(timestamp).isNotBlank();
            String body = "";
            if (request instanceof MockClientHttpRequest mockRequest) {
                body = mockRequest.getBodyAsString();
            }
            long parsedTimestamp = Long.parseLong(timestamp);
            assertThat(signature).isEqualTo(
                    ElectroCoRequestSigner.sign(
                            method, path, parsedTimestamp, body, SECRET));
        };
    }

    private static BillerRequest request(String meterNumber, String amount) {
        return new BillerRequest(
                "REF-1001",
                "ELECTROCO",
                "ELECTRICITY",
                Money.egp(amount),
                Map.of("meterNumber", meterNumber));
    }
}
