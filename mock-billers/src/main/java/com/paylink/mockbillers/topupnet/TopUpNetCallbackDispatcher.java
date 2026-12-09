package com.paylink.mockbillers.topupnet;

import com.paylink.mockbillers.topupnet.dto.TopUpNetCallbackPayload;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class TopUpNetCallbackDispatcher {

  private static final Logger LOGGER = LoggerFactory.getLogger(TopUpNetCallbackDispatcher.class);

  private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
  private final RestClient restClient;

  public TopUpNetCallbackDispatcher(RestClient.Builder builder) {
    this.restClient = builder.build();
  }

  public void scheduleCallback(
      String callbackUrl,
      TopUpNetCallbackPayload payload,
      long delayMs,
      int deliveries) {
    if (callbackUrl == null || callbackUrl.isBlank() || deliveries <= 0) {
      return;
    }
    scheduler.schedule(
        () -> {
          for (int i = 0; i < deliveries; i++) {
            sendOnce(callbackUrl, payload, i + 1, deliveries);
          }
        },
        Math.max(0L, delayMs),
        TimeUnit.MILLISECONDS);
  }

  private void sendOnce(
      String callbackUrl,
      TopUpNetCallbackPayload payload,
      int attempt,
      int totalDeliveries) {
    try {
      restClient.post()
          .uri(callbackUrl)
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .body(payload)
          .retrieve()
          .toBodilessEntity();
      LOGGER.info(
          "Delivered TopUpNet callback {}/{} for reference {} with status {}",
          attempt,
          totalDeliveries,
          payload.referenceId(),
          payload.status());
    } catch (RuntimeException ex) {
      LOGGER.warn(
          "Failed delivering TopUpNet callback {}/{} to {} for reference {}: {}",
          attempt,
          totalDeliveries,
          callbackUrl,
          payload.referenceId(),
          ex.getMessage());
    }
  }

  @PreDestroy
  void shutdown() {
    scheduler.shutdownNow();
  }
}
