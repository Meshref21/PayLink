package com.paylink.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Local development adapter; production deployments should provide a real gateway. */
@Component
public class LoggingNotificationGateway implements NotificationGateway {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(LoggingNotificationGateway.class);

  @Override
  public void send(
      NotificationChannel channel, String recipient, String subject, String content) {
    LOGGER.info("Accepted {} notification by local delivery adapter", channel);
  }
}
