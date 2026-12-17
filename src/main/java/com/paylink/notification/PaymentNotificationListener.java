package com.paylink.notification;

import com.paylink.account.UserRepository;
import com.paylink.payment.PaymentOutcomeEvent;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class PaymentNotificationListener {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(PaymentNotificationListener.class);
  private static final List<NotificationChannel> PAYMENT_CHANNELS =
      List.of(NotificationChannel.SMS, NotificationChannel.PUSH);

  private final NotificationRepository notifications;
  private final MessageTemplateRepository templates;
  private final UserRepository users;
  private final PaymentRepository payments;
  private final NotificationDeliveryService deliveryService;

  public PaymentNotificationListener(
      NotificationRepository notifications,
      MessageTemplateRepository templates,
      UserRepository users,
      PaymentRepository payments,
      NotificationDeliveryService deliveryService) {
    this.notifications = notifications;
    this.templates = templates;
    this.users = users;
    this.payments = payments;
    this.deliveryService = deliveryService;
  }

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void queueNotifications(PaymentOutcomeEvent event) {
    // Notification setup must never roll back the business transaction (Wave 5 Task 3).
    // A missing template or lookup failure is logged; the refund/hold movement still commits.
    try {
      queue(event);
    } catch (RuntimeException exception) {
      LOGGER.error(
          "Could not queue notifications for payment {}", event.paymentId(), exception);
    }
  }

  private void queue(PaymentOutcomeEvent event) {
    NotificationEventType eventType = eventType(event.status());
    for (NotificationChannel channel : PAYMENT_CHANNELS) {
      MessageTemplate template =
          templates
              .findByEventTypeAndChannelAndActiveTrue(eventType, channel)
              .orElseThrow(
                  () ->
                      new IllegalStateException(
                          "No active "
                              + channel
                              + " message template for "
                              + eventType));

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

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void dispatchAfterCommit(PaymentOutcomeEvent event) {
    try {
      deliveryService.dispatchForPayment(event.paymentId());
    } catch (RuntimeException exception) {
      LOGGER.error(
          "Could not dispatch notifications for payment {}", event.paymentId(), exception);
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

  private static NotificationEventType eventType(PaymentStatus status) {
    return switch (status) {
      case COMPLETED -> NotificationEventType.COMPLETED;
      // A refunded payment is announced to the customer as "failed": there is no
      // separate REFUNDED message template (Wave 5 Task 3, Option A).
      case FAILED, REFUNDED -> NotificationEventType.FAILED;
      default ->
          throw new IllegalArgumentException(
              "Notifications require a final payment status, got " + status);
    };
  }

  private static String recipient(
      PaymentOutcomeEvent event, NotificationChannel channel) {
    return switch (channel) {
      case SMS -> event.phoneNumber();
      case PUSH -> event.customerId().toString();
      case EMAIL -> event.email();
    };
  }

  private static String render(String template, PaymentOutcomeEvent event) {
    String reason =
        event.reason() == null || event.reason().isBlank() ? "Confirmed" : event.reason();
    return template
        .replace("{reference}", event.referenceCode())
        .replace("{biller}", event.billerCode())
        .replace("{amount}", event.amount().toPlainString())
        .replace("{status}", event.status().name())
        .replace("{reason}", reason);
  }
}
