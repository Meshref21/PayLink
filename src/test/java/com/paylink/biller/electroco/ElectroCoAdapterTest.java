package com.paylink.biller.electroco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.shared.money.Money;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ElectroCoAdapterTest {
    private ElectroCoAdapter adapter;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://mock-billers:8081");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new ElectroCoAdapter(builder.build());
    }

    @Test
    void healthyInquiryMapsToBillerResponse() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/bills/EL-1001"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        """
                                {"meterNumber":"EL-1001","customerName":"Ahmed Hassan","amountDue":250.50,"currency":"EGP","status":"UNPAID"}
                                """,
                        MediaType.APPLICATION_JSON));

        BillerResponse response = adapter.inquire(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("UNPAID");
        assertThat(response.reference()).isEqualTo("REF-1001");
        assertThat(response.message()).contains("250.50");
        server.verify();
    }

    @Test
    void healthyPaymentMapsToConfirmedBillerResponse() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"transactionId":"EC-123","referenceId":"REF-1001","status":"CONFIRMED"}
                        """, MediaType.APPLICATION_JSON));

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("CONFIRMED");
        assertThat(response.reference()).isEqualTo("REF-1001");
        assertThat(response.billerTransactionId()).isEqualTo("EC-123");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void meterNotFoundMapsToClearNonRetryableFailure() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/bills/EL-9999"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        BillerResponse response = adapter.inquire(request("EL-9999", "250.50"));

        assertThat(response.status()).isEqualTo("METER_NOT_FOUND");
        assertThat(response.message()).contains("meter");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void refuseMapsToDeclinedBillerResponse() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"BILLER_REFUSED\",\"message\":\"Payment refused by ElectroCo\"}"));

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("REFUSED");
        assertThat(response.message()).isEqualTo("Payment refused by ElectroCo");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void serverErrorMapsToUnavailableFailure() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("UNAVAILABLE");
        assertThat(response.timedOut()).isFalse();
        server.verify();
    }

    @Test
    void timeoutMapsToTimedOutFailure() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments"))
                .andRespond(request -> {
                    throw new java.net.SocketTimeoutException("Read timed out");
                });

        BillerResponse response = adapter.pay(request("EL-1001", "250.50"));

        assertThat(response.status()).isEqualTo("TIMED_OUT");
        assertThat(response.timedOut()).isTrue();
        server.verify();
    }

    @Test
    void queryStatusMapsConfirmedRefusedNotFoundAndTimeout() {
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments/REF-1001"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"transactionId":"EC-555","referenceId":"REF-1001","status":"CONFIRMED"}
                        """, MediaType.APPLICATION_JSON));
        BillerResponse confirmed = adapter.queryStatus("REF-1001");
        assertThat(confirmed.status()).isEqualTo("CONFIRMED");
        assertThat(confirmed.billerTransactionId()).isEqualTo("EC-555");
        assertThat(confirmed.timedOut()).isFalse();
        server.verify();

        server.reset();
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments/REF-1002"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"BILLER_REFUSED\",\"message\":\"Payment refused\"}"));
        BillerResponse refused = adapter.queryStatus("REF-1002");
        assertThat(refused.status()).isEqualTo("REFUSED");
        assertThat(refused.message()).isEqualTo("Payment refused");
        assertThat(refused.timedOut()).isFalse();
        server.verify();

        server.reset();
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments/REF-1003"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        BillerResponse notFound = adapter.queryStatus("REF-1003");
        assertThat(notFound.status()).isEqualTo("NOT_FOUND");
        assertThat(notFound.timedOut()).isFalse();
        server.verify();

        server.reset();
        server.expect(requestTo("http://mock-billers:8081/api/electroco/payments/REF-1004"))
                .andRespond(request -> {
                    throw new java.net.SocketTimeoutException("Read timed out");
                });
        BillerResponse timedOut = adapter.queryStatus("REF-1004");
        assertThat(timedOut.status()).isEqualTo("TIMED_OUT");
        assertThat(timedOut.timedOut()).isTrue();
        server.verify();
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
