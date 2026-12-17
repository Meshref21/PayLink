package com.paylink.notification;

import com.paylink.account.UserRepository;
import com.paylink.payment.PaymentEventConsumer;
import com.paylink.payment.PaymentEventReceipt;
import com.paylink.payment.PaymentEventReceiptRepository;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.payment.PaymentStatusChangedEvent;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PaymentNotificationListener implements PaymentEventConsumer {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(PaymentNotificationListener.class);
  private static final String CONSUMER_NAME = "notifications";
  private static final List<NotificationChannel> PAYMENT_CHANNELS =
      List.of(NotificationChannel.SMS, NotificationChannel.PUSH);

  private final NotificationRepository notifications;
  private final MessageTemplateRepository templates;
  private final UserRepository users;
  private final PaymentRepository payments;
  private final PaymentEventReceiptRepository receipts;
  private final NotificationDeliveryService deliveryService;

  public PaymentNotificationListener(
      NotificationRepository notifications,
      MessageTemplateRepository templates,
      UserRepository users,
      PaymentRepository payments,
      PaymentEventReceiptRepository receipts,
      NotificationDeliveryService deliveryService) {
    this.notifications = notifications;
    this.templates = templates;
    this.users = users;
    this.payments = payments;
    this.receipts = receipts;
    this.deliveryService = deliveryService;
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
    if (event.status() == PaymentStatus.COMPLETED
        || (event.status() == PaymentStatus.REFUNDED
            && event.fromStatus() == PaymentStatus.FAILED)) {
      queueNotifications(event);
    }
  }

  @Scheduled(fixedDelayString = "${paylink.notifications.dispatch-delay:5000}")
  public void retryPendingNotifications() {
    try {
      deliveryService.retryPendingNotifications();
    } catch (RuntimeException exception) {
      LOGGER.error("Could not dispatch pending notifications", exception);
    }
  }

  private void queueNotifications(PaymentStatusChangedEvent event) {
    NotificationEventType eventType = eventType(event.status());
    for (NotificationChannel channel : PAYMENT_CHANNELS) {
      MessageTemplate template =
          templates
              .findByEventTypeAndChannelAndActiveTrue(eventType, channel)
              .orElseThrow(
                  () ->
                      new IllegalStateException(
                          "No active " + channel + " message template for " + eventType));

      Notification notification = new Notification();
      notification.setUser(users.getReferenceById(event.customerId()));
      notification.setPayment(payments.getReferenceById(event.paymentId()));
      notification.setMessageTemplate(template);
      notification.setEventType(eventType);
      notification.setChannel(channel);
      notification.setRecipient(recipient(event, channel));
      notification.setContent(render(template.getBody(), event));
      notification.setStatus(NotificationStatus.PENDING);
      notifications.save(notification);
    }
  }

  private static NotificationEventType eventType(PaymentStatus status) {
    return switch (status) {
      case COMPLETED -> NotificationEventType.COMPLETED;
      case FAILED, REFUNDED -> NotificationEventType.FAILED;
      default ->
          throw new IllegalArgumentException(
              "Notifications require a final payment status, got " + status);
    };
  }

  private static String recipient(
      PaymentStatusChangedEvent event, NotificationChannel channel) {
    return switch (channel) {
      case SMS -> event.phoneNumber();
      case PUSH -> event.customerId().toString();
      case EMAIL -> event.email();
    };
  }

  private static String render(String template, PaymentStatusChangedEvent event) {
    String reason =
        event.reason() == null || event.reason().isBlank() ? "Confirmed" : event.reason();
    return template
        .replace("{reference}", event.referenceCode())
        .replace("{biller}", event.billerCode())
        .replace("{amount}", event.amount().toPlainString())
        .replace(
            "{status}",
            event.status() == PaymentStatus.REFUNDED ? PaymentStatus.FAILED.name() : event.status().name())
        .replace("{reason}", reason);
  }
}
