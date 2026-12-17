package com.paylink.payment;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentOutboxRepository extends JpaRepository<PaymentOutboxEntry, UUID> {

  List<PaymentOutboxEntry> findTop100ByPublishedAtIsNullOrderByCreatedAtAsc();
}
