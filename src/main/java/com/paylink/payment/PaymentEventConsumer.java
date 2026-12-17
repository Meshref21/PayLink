package com.paylink.payment;

public interface PaymentEventConsumer {

  String consumerName();

  void consume(PaymentStatusChangedEvent event);
}
