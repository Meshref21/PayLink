package com.paylink.notification;

/** Adapter boundary for SMS, push, and email delivery providers. */
public interface NotificationGateway {

  void send(
      NotificationChannel channel, String recipient, String subject, String content);
}
