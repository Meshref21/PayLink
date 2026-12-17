package com.paylink.payment;

import java.util.List;
import org.springframework.stereotype.Component;

/** Delivers each event to every consumer, reporting failures after all have run. */
@Component
public class PaymentEventBus {

  private final List<PaymentEventConsumer> consumers;

  public PaymentEventBus(List<PaymentEventConsumer> consumers) {
    this.consumers = List.copyOf(consumers);
  }

  public void publish(PaymentStatusChangedEvent event) {
    PaymentEventDeliveryException deliveryFailure =
        new PaymentEventDeliveryException("One or more payment event consumers failed");
    for (PaymentEventConsumer consumer : consumers) {
      try {
        consumer.consume(event);
      } catch (RuntimeException failure) {
        deliveryFailure.addSuppressed(
            new IllegalStateException(
                "Payment event consumer '" + consumer.getClass().getName() + "' failed", failure));
      }
    }
    if (deliveryFailure.getSuppressed().length > 0) {
      throw deliveryFailure;
    }
  }
}
