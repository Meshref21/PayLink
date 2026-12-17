package com.paylink.payment;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Plans Unknown-payment retries from committed status events. */
@Component
public class PaymentRetrySchedulingConsumer implements PaymentEventConsumer {

  private static final String CONSUMER_NAME = "reconciliation";

  private final PaymentEventReceiptRepository receipts;
  private final RetryScheduler retryScheduler;

  public PaymentRetrySchedulingConsumer(
      PaymentEventReceiptRepository receipts, RetryScheduler retryScheduler) {
    this.receipts = receipts;
    this.retryScheduler = retryScheduler;
  }

  @Override
  public String consumerName() {
    return CONSUMER_NAME;
  }

  @Override
  @Transactional
  public void consume(PaymentStatusChangedEvent event) {
    if (receipts.existsByEventIdAndConsumerName(event.eventId(), CONSUMER_NAME)) {
      return;
    }
    receipts.saveAndFlush(new PaymentEventReceipt(event.eventId(), CONSUMER_NAME));
    if (event.status() == PaymentStatus.UNKNOWN) {
      retryScheduler.schedulePayment(event.paymentId());
    }
  }
}
