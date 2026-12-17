package com.paylink.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends queued notifications at least once: a process failure after an external send but
 * before the database marks it delivered can cause that same notification to be sent again.
 */
@Service
public class NotificationDeliveryService {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(NotificationDeliveryService.class);
  private static final int MAX_RETRIES = 3;
  private static final int MAX_ATTEMPTS = MAX_RETRIES + 1;

  private final NotificationRepository notifications;
  private final NotificationGateway gateway;

  public NotificationDeliveryService(
      NotificationRepository notifications, NotificationGateway gateway) {
    this.notifications = notifications;
    this.gateway = gateway;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void dispatchForPayment(UUID paymentId) {
    List<Notification> queued = notifications.findByPayment_IdOrderByCreatedAtAsc(paymentId);
    for (Notification notification : queued) {
      if (notification.getStatus() == NotificationStatus.PENDING) {
        dispatch(notification);
      }
    }
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void retryPendingNotifications() {
    List<Notification> pending =
        notifications.findByStatusOrderByCreatedAtAsc(NotificationStatus.PENDING);
    for (Notification notification : pending) {
      dispatch(notification);
    }
  }

  private void dispatch(Notification notification) {
    for (int attempt = notification.getRetryCount() + 1;
        attempt <= MAX_ATTEMPTS;
        attempt++) {
      RuntimeException sendFailure = null;
      try {
        gateway.send(
            notification.getChannel(),
            notification.getRecipient(),
            notification.getMessageTemplate().getSubject(),
            notification.getContent());
      } catch (RuntimeException exception) {
        sendFailure = exception;
      }

      if (sendFailure == null) {
        notification.setStatus(NotificationStatus.DELIVERED);
        notification.setSentAt(Instant.now());
        notification.setLastError(null);
        notifications.saveAndFlush(notification);
        return;
      }

      notification.setRetryCount(Math.min(attempt, MAX_RETRIES));
      notification.setLastError(sendFailure.getMessage());
      boolean exhausted = attempt == MAX_ATTEMPTS;
      notification.setStatus(
          exhausted ? NotificationStatus.UNDELIVERED : NotificationStatus.PENDING);
      notifications.saveAndFlush(notification);
      if (exhausted) {
        LOGGER.error(
            "Notification {} was undelivered after {} attempts",
            notification.getId(),
            MAX_ATTEMPTS,
            sendFailure);
      } else {
        LOGGER.warn(
            "Notification {} attempt {} failed; it will be retried",
            notification.getId(),
            attempt,
            sendFailure);
      }
    }
  }
}
