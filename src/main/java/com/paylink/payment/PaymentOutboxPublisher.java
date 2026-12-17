package com.paylink.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Publishes committed outbox entries; each entry is attempted independently. */
@Component
public class PaymentOutboxPublisher {

  private static final Logger LOGGER = LoggerFactory.getLogger(PaymentOutboxPublisher.class);

  private final PaymentOutboxRepository outbox;
  private final PaymentEventBus eventBus;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public PaymentOutboxPublisher(
      PaymentOutboxRepository outbox,
      PaymentEventBus eventBus,
      ObjectMapper objectMapper,
      Clock clock) {
    this.outbox = outbox;
    this.eventBus = eventBus;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "${paylink.outbox.poll-ms:1000}")
  public void publishPendingEvents() {
    List<PaymentOutboxEntry> pending = outbox.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc();
    for (PaymentOutboxEntry entry : pending) {
      try {
        PaymentStatusChangedEvent event =
            objectMapper.readValue(entry.getPayload(), PaymentStatusChangedEvent.class);
        if (!entry.getId().equals(event.eventId())) {
          throw new IllegalStateException("Outbox ID does not match event ID");
        }
        eventBus.publish(event);
        entry.setPublishedAt(clock.instant());
        entry.setLastError(null);
      } catch (JsonProcessingException | RuntimeException failure) {
        entry.setAttemptCount(entry.getAttemptCount() + 1);
        entry.setLastError(errorMessage(failure));
        LOGGER.error("Could not publish payment outbox event {}", entry.getId(), failure);
      }
      try {
        outbox.save(entry);
      } catch (RuntimeException persistenceFailure) {
        LOGGER.error("Could not update payment outbox event {}", entry.getId(), persistenceFailure);
      }
    }
  }

  private static String errorMessage(Exception failure) {
    String message = failure.getMessage();
    if (message == null || message.isBlank()) {
      return failure.getClass().getSimpleName();
    }
    return message.length() <= 2000 ? message : message.substring(0, 2000);
  }
}
