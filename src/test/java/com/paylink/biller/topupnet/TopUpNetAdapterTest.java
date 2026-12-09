package com.paylink.biller.topupnet;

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

class TopUpNetAdapterTest {

  private static final String BASE_URL = "http://mock-billers:8081";
  private static final String CALLBACK_URL = "http://app:8080/api/callbacks/topupnet";

  private TopUpNetAdapter adapter;
  private MockRestServiceServer server;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
    server = MockRestServiceServer.bindTo(builder).build();
    adapter = new TopUpNetAdapter(builder.build(), CALLBACK_URL);
  }

  @Test
  void inquiryReturnsEligibleWithoutFixedAmountDue() {
    server
        .expect(requestTo(BASE_URL + "/api/topupnet/inquiry"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("\"01012345678\"")))
        .andRespond(
            withSuccess(
                """
                {"phoneNumber":"01012345678","carrier":"TopUpNet","eligible":true,"status":"ELIGIBLE","message":"Eligible"}
                """,
                MediaType.APPLICATION_JSON));

    BillerResponse response = adapter.inquire(request("01012345678", "100.00"));

    assertThat(response.status()).isEqualTo("ELIGIBLE");
    assertThat(response.amountDue()).isNull();
    assertThat(response.timedOut()).isFalse();
    server.verify();
  }

  @Test
  void inquiryTranslatesNotFoundSubscriber() {
    server
        .expect(requestTo(BASE_URL + "/api/topupnet/inquiry"))
        .andRespond(withStatus(HttpStatus.NOT_FOUND));

    BillerResponse response = adapter.inquire(request("01099999999", "100.00"));

    assertThat(response.status()).isEqualTo("NOT_FOUND");
    assertThat(response.timedOut()).isFalse();
    server.verify();
  }

  @Test
  void paySendsCallbackUrlAndMapsAccepted202() {
    server
        .expect(requestTo(BASE_URL + "/api/topupnet/topup"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(org.hamcrest.Matchers.containsString(CALLBACK_URL)))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("\"01012345678\"")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("100.00")))
        .andRespond(
            withStatus(HttpStatus.ACCEPTED)
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    """
                    {"transactionId":"TUN-123","referenceId":"REF-TOPUP-1","status":"ACCEPTED","message":"Accepted"}
                    """));

    BillerResponse response = adapter.pay(request("01012345678", "100.00"));

    assertThat(response.status()).isEqualTo("ACCEPTED");
    assertThat(response.reference()).isEqualTo("REF-TOPUP-1");
    assertThat(response.billerTransactionId()).isEqualTo("TUN-123");
    assertThat(response.timedOut()).isFalse();
    server.verify();
  }

  @Test
  void payTranslatesRefusalServerErrorAndTimeout() {
    server
        .expect(requestTo(BASE_URL + "/api/topupnet/topup"))
        .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY));
    assertThat(adapter.pay(request("01000000000", "50.00")).status()).isEqualTo("REFUSED");
    server.verify();

    server.reset();
    server
        .expect(requestTo(BASE_URL + "/api/topupnet/topup"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
    assertThat(adapter.pay(request("01012345678", "50.00")).status()).isEqualTo("UNAVAILABLE");
    server.verify();

    server.reset();
    server
        .expect(requestTo(BASE_URL + "/api/topupnet/topup"))
        .andRespond(
            req -> {
              throw new SocketTimeoutException("Read timed out");
            });
    BillerResponse timedOut = adapter.pay(request("01000009999", "50.00"));
    assertThat(timedOut.status()).isEqualTo("TIMED_OUT");
    assertThat(timedOut.timedOut()).isTrue();
    server.verify();
  }

  @Test
  void queryStatusReturnsUnavailableNotice() {
    BillerResponse response = adapter.queryStatus("REF-TOPUP-1");

    assertThat(response.status()).isEqualTo("UNAVAILABLE");
    assertThat(response.timedOut()).isFalse();
  }

  private static BillerRequest request(String phoneNumber, String amount) {
    return new BillerRequest(
        "REF-TOPUP-1",
        "TOPUP_NET",
        "MOBILE_TOPUP",
        Money.egp(amount),
        Map.of("phone_number", phoneNumber));
  }
}
