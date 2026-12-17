package com.paylink.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.account.User;
import com.paylink.catalog.Biller;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Persists transition history and its event atomically with the owning payment update. */
@Component
public class PaymentStatusChangeRecorder {

  private static final String EVENT_TYPE = "PAYMENT_STATUS_CHANGED";

  private final PaymentStatusTransitionRepository transitions;
  private final PaymentOutboxRepository outbox;
  private final ObjectMapper objectMapper;

  public PaymentStatusChangeRecorder(
      PaymentStatusTransitionRepository transitions,
      PaymentOutboxRepository outbox,
      ObjectMapper objectMapper) {
    this.transitions = transitions;
    this.outbox = outbox;
    this.objectMapper = objectMapper;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void record(Payment payment, PaymentStatus from, PaymentStatus to, String reason) {
    record(payment, from, to, reason, reason);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void record(
      Payment payment,
      PaymentStatus from,
      PaymentStatus to,
      String transitionReason,
      String eventReason) {
    transitions.save(new PaymentStatusTransition(payment, from, to, transitionReason));

    UUID eventId = UUID.randomUUID();
    User customer = payment.getCustomer();
    Biller biller = payment.getBiller();
    PaymentStatusChangedEvent event =
        new PaymentStatusChangedEvent(
            eventId,
            payment.getId(),
            from,
            to,
            customer == null ? null : customer.getId(),
            customer == null ? null : customer.getPhoneNumber(),
            customer == null ? null : customer.getEmail(),
            payment.getReferenceCode(),
            biller == null ? null : biller.getCode(),
            payment.getTotalAmount(),
            eventReason);
    try {
      outbox.save(
          new PaymentOutboxEntry(
              eventId, EVENT_TYPE, objectMapper.writeValueAsString(event)));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Could not serialize payment status event", e);
    }
  }
}
