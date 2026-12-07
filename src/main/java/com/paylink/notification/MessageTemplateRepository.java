package com.paylink.notification;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageTemplateRepository extends JpaRepository<MessageTemplate, UUID> {

  Optional<MessageTemplate> findByEventTypeAndChannelAndActiveTrue(
      NotificationEventType eventType, NotificationChannel channel);
}
