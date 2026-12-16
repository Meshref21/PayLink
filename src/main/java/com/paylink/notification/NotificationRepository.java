package com.paylink.notification;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

  List<Notification> findByPayment_IdOrderByCreatedAtAsc(UUID paymentId);

  List<Notification> findByPayment_IdOrderByCreatedAtAscIdAsc(UUID paymentId);

  List<Notification> findByStatusOrderByCreatedAtAsc(NotificationStatus status);
}
