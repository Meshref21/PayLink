package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentEventBusTest {

  @Test
  void invokesEveryConsumerAndReportsFailureAfterwards() {
    PaymentEventConsumer failedConsumer = mock(PaymentEventConsumer.class);
    PaymentEventConsumer successfulConsumer = mock(PaymentEventConsumer.class);
    when(failedConsumer.consumerName()).thenReturn("failed");
    when(successfulConsumer.consumerName()).thenReturn("successful");
    PaymentStatusChangedEvent event =
        new PaymentStatusChangedEvent(
            UUID.randomUUID(),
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
    org.mockito.Mockito.doThrow(new IllegalStateException("consumer failed"))
        .when(failedConsumer)
        .consume(event);

    PaymentEventBus bus = new PaymentEventBus(List.of(failedConsumer, successfulConsumer));

    assertThatThrownBy(() -> bus.publish(event))
        .isInstanceOf(PaymentEventDeliveryException.class)
        .satisfies(failure -> assertThat(failure.getSuppressed()).hasSize(1));
    verify(successfulConsumer).consume(event);
  }
}
