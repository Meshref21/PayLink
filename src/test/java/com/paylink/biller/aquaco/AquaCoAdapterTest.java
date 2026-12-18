package com.paylink.biller.aquaco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.shared.money.Money;
import java.net.SocketTimeoutException;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AquaCoAdapterTest {
    private AquaCoAdapter adapter;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://mock-billers:8081");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new AquaCoAdapter(builder.build());
    }

    @Test
    void inquiryTranslatesXmlResponseIntoPayLinkResponse() {
        server.expect(requestTo("http://mock-billers:8081/aquaco/inquiry"))
                .andExpect(method(HttpMethod.POST))
                // The real mock consumes XML only: regressions to JSON must fail here.
                .andExpect(request -> org.assertj.core.api.Assertions.assertThat(
                        request.getHeaders().getContentType())
                        .isEqualTo(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<accountNumber>200001</accountNumber>")))
                .andRespond(withSuccess("""
                        <AquaCoInquiryResponse>
                          <accountNumber>200001</accountNumber>
                          <amountDue>180.00</amountDue>
                          <currency>EGP</currency>
                        </AquaCoInquiryResponse>
                        """, MediaType.APPLICATION_XML));

        BillerResponse response = adapter.inquire(request("200001", "180.00"));

        assertThat(response.status()).isEqualTo("UNPAID");
        assertThat(response.amountDue()).isEqualTo(Money.egp("180.00"));
        assertThat(response.message()).doesNotContain("AquaCo");
        server.verify();
    }

    @Test
    void inquiryTranslatesUnknownAccountWithoutLeakingProviderCode() {
        server.expect(requestTo("http://mock-billers:8081/aquaco/inquiry"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_XML)
                        .body("""
                                <AquaCoError>
                                  <errorCode>AQUACO_ACCOUNT_NOT_FOUND</errorCode>
                                  <message>Account not found at AquaCo</message>
                                </AquaCoError>
                                """));

        BillerResponse response = adapter.inquire(request("999999", "1.00"));

        assertThat(response.status()).isEqualTo("NOT_FOUND");
        assertThat(response.message()).doesNotContain("AQUACO", "AquaCo");
        server.verify();
    }

    @Test
    void paymentTranslatesSuccessToConfirmed() {
        server.expect(requestTo("http://mock-billers:8081/aquaco/pay"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> org.assertj.core.api.Assertions.assertThat(
                        request.getHeaders().getContentType())
                        .isEqualTo(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "<amount>50.00</amount>")))
                .andRespond(withSuccess("""
                        <AquaCoPaymentResponse>
                          <accountNumber>200001</accountNumber>
                          <transactionId>AQ-transaction-1</transactionId>
                          <status>SUCCESS</status>
                          <amountPaid>50.00</amountPaid>
                          <amountDue>130.00</amountDue>
                        </AquaCoPaymentResponse>
                        """, MediaType.APPLICATION_XML));

        BillerResponse response = adapter.pay(request("200001", "50.00"));

        assertThat(response.status()).isEqualTo("CONFIRMED");
        assertThat(response.reference()).isEqualTo("REF-1");
        assertThat(response.billerTransactionId()).isEqualTo("AQ-transaction-1");
        assertThat(response.message()).doesNotContain("AquaCo");
        server.verify();
    }

    @Test
    void paymentRefusalIsTranslatedToGenericRefusedStatus() {
        server.expect(requestTo("http://mock-billers:8081/aquaco/pay"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_XML)
                        .body("""
                                <AquaCoError>
                                  <errorCode>AQUACO_AMOUNT_EXCEEDS_BILL</errorCode>
                                  <message>Payment amount exceeds the amount due</message>
                                </AquaCoError>
                                """));

        BillerResponse response = adapter.pay(request("200001", "200.00"));

        assertThat(response.status()).isEqualTo("REFUSED");
        assertThat(response.message()).doesNotContain("AQUACO", "AquaCo");
        server.verify();
    }

    @Test
    void timeoutIsTranslatedToPayLinkTimeout() {
        server.expect(requestTo("http://mock-billers:8081/aquaco/pay"))
                .andRespond(request -> {
                    throw new SocketTimeoutException("Read timed out");
                });

        BillerResponse response = adapter.pay(request("200001", "50.00"));

        assertThat(response.status()).isEqualTo("TIMED_OUT");
        assertThat(response.timedOut()).isTrue();
        server.verify();
    }

    private static BillerRequest request(String accountNumber, String amount) {
        return new BillerRequest(
                "REF-1",
                "AQUACO",
                "WATER",
                Money.egp(amount),
                Map.of("accountNumber", accountNumber));
    }
}
