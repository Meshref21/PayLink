package com.paylink.mockbillers.topupnet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "paylink.mock.topupnet.callback-delay-ms=20",
      "paylink.mock.topupnet.timeout-delay-ms=120"
    })
@AutoConfigureMockMvc
class TopUpNetControllerTest {

  @Autowired private MockMvc mockMvc;

  private HttpServer callbackServer;

  @BeforeEach
  void resetFaultMode() throws Exception {
    mockMvc
        .perform(
            put("/admin/faults/topupnet")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mode\":\"HEALTHY\"}"))
        .andExpect(status().isOk());
  }

  @AfterEach
  void stopCallbackServer() {
    if (callbackServer != null) {
      callbackServer.stop(0);
    }
  }

  @Test
  void inquiryReturnsEligibleForValidPhone() throws Exception {
    mockMvc
        .perform(
            post("/api/topupnet/inquiry")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content("{\"phoneNumber\":\"01012345678\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.eligible").value(true))
        .andExpect(jsonPath("$.status").value("ELIGIBLE"));
  }

  @Test
  void inquiryReturnsNotFoundForUnknownSubscriberTrigger() throws Exception {
    mockMvc
        .perform(
            post("/api/topupnet/inquiry")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content("{\"phoneNumber\":\"01099999999\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.errorCode").value("TOPUPNET_SUBSCRIBER_NOT_FOUND"));
  }

  @Test
  void normalTopUpReturnsAcceptedAndDeliversSingleSuccessCallback() throws Exception {
    List<String> payloads = new CopyOnWriteArrayList<>();
    CountDownLatch latch = new CountDownLatch(1);
    String callbackUrl = startCallbackServer(payloads, latch);

    mockMvc
        .perform(
            post("/api/topupnet/topup")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"referenceId":"PAY-101","phoneNumber":"01012345678","amount":50.00,"currency":"EGP","callbackUrl":"%s"}
                    """
                        .formatted(callbackUrl)))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("ACCEPTED"))
        .andExpect(jsonPath("$.referenceId").value("PAY-101"));

    assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
    assertThat(payloads).hasSize(1);
    assertThat(payloads.get(0)).contains("\"referenceId\":\"PAY-101\"", "\"status\":\"SUCCESS\"");
  }

  @Test
  void failingPhoneTriggerDeliversFailedCallback() throws Exception {
    List<String> payloads = new CopyOnWriteArrayList<>();
    CountDownLatch latch = new CountDownLatch(1);
    String callbackUrl = startCallbackServer(payloads, latch);

    mockMvc
        .perform(
            post("/api/topupnet/topup")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"referenceId":"PAY-102","phoneNumber":"01000000000","amount":50.00,"currency":"EGP","callbackUrl":"%s"}
                    """
                        .formatted(callbackUrl)))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("ACCEPTED"));

    assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
    assertThat(payloads).hasSize(1);
    assertThat(payloads.get(0)).contains("\"referenceId\":\"PAY-102\"", "\"status\":\"FAILED\"");
  }

  @Test
  void duplicateTriggerDeliversSuccessCallbackTwice() throws Exception {
    List<String> payloads = new CopyOnWriteArrayList<>();
    CountDownLatch latch = new CountDownLatch(2);
    String callbackUrl = startCallbackServer(payloads, latch);

    mockMvc
        .perform(
            post("/api/topupnet/topup")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"referenceId":"PAY-103","phoneNumber":"01000006666","amount":50.00,"currency":"EGP","callbackUrl":"%s"}
                    """
                        .formatted(callbackUrl)))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("ACCEPTED"));

    assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
    assertThat(payloads).hasSize(2);
    assertThat(payloads.get(0)).isEqualTo(payloads.get(1));
  }

  @Test
  void timeoutTriggerDelaysInitialResponse() throws Exception {
    long startMs = System.currentTimeMillis();
    mockMvc
        .perform(
            post("/api/topupnet/topup")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"referenceId":"PAY-104","phoneNumber":"01000009999","amount":50.00,"currency":"EGP","callbackUrl":"http://localhost:9999/unused"}
                    """))
        .andExpect(status().isAccepted());
    long elapsedMs = System.currentTimeMillis() - startMs;
    assertThat(elapsedMs).isGreaterThanOrEqualTo(100L);
  }

  private String startCallbackServer(List<String> payloads, CountDownLatch latch)
      throws IOException {
    callbackServer = HttpServer.create(new InetSocketAddress(0), 0);
    callbackServer.createContext(
        "/api/callbacks/topupnet",
        exchange -> {
          byte[] body = exchange.getRequestBody().readAllBytes();
          payloads.add(new String(body, StandardCharsets.UTF_8));
          byte[] resp = "{\"status\":\"OK\"}".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, resp.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(resp);
          }
          latch.countDown();
        });
    callbackServer.start();
    return "http://localhost:" + callbackServer.getAddress().getPort() + "/api/callbacks/topupnet";
  }
}
