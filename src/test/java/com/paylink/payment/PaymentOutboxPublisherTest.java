package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class PaymentOutboxPublisherTest {

  @Test
  void failedEventStaysPendingAndDoesNotBlockLaterEventsThenRetries() throws Exception {
    PaymentOutboxRepository outbox = mock(PaymentOutboxRepository.class);
    PaymentEventBus eventBus = mock(PaymentEventBus.class);
    ObjectMapper objectMapper = new ObjectMapper();
    Clock clock = Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC);

    PaymentOutboxEntry failed = entry(objectMapper);
    PaymentOutboxEntry behind = entry(objectMapper);
    when(outbox.findTop100ByPublishedAtIsNullOrderByCreatedAtAsc())
        .thenReturn(List.of(failed, behind), List.of(failed));

    AtomicBoolean failFirstEvent = new AtomicBoolean(true);
    doAnswer(
            invocation -> {
              PaymentStatusChangedEvent event = invocation.getArgument(0);
              if (event.eventId().equals(failed.getId()) && failFirstEvent.getAndSet(false)) {
                throw new IllegalStateException("bus unavailable");
              }
              return null;
            })
        .when(eventBus)
        .publish(any(PaymentStatusChangedEvent.class));

    PaymentOutboxPublisher publisher =
        new PaymentOutboxPublisher(outbox, eventBus, objectMapper, clock);

    publisher.publishPendingEvents();

    assertThat(failed.getPublishedAt()).isNull();
    assertThat(failed.getAttemptCount()).isEqualTo(1);
    assertThat(behind.getPublishedAt()).isEqualTo(clock.instant());

    publisher.publishPendingEvents();

    assertThat(failed.getPublishedAt()).isEqualTo(clock.instant());
    assertThat(failed.getAttemptCount()).isEqualTo(1);

    org.mockito.Mockito.verify(outbox, org.mockito.Mockito.times(3)).save(any());
  }

  private static PaymentOutboxEntry entry(ObjectMapper objectMapper) throws Exception {
    UUID eventId = UUID.randomUUID();
    PaymentStatusChangedEvent event =
        new PaymentStatusChangedEvent(
            eventId,
            UUID.randomUUID(),
            PaymentStatus.SENT_TO_BILLER,
            PaymentStatus.COMPLETED,
            UUID.randomUUID(),
            "01000000000",
            "person@example.test",
            "PAY-1",
            "BILLER",
            null,
            "confirmed");
    return new PaymentOutboxEntry(
        eventId, "PAYMENT_STATUS_CHANGED", objectMapper.writeValueAsString(event));
  }
}
