package com.paylink.payment;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentEventReceiptRepository extends JpaRepository<PaymentEventReceipt, UUID> {

  boolean existsByEventIdAndConsumerName(UUID eventId, String consumerName);
}
