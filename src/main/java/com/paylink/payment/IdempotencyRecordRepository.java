package com.paylink.payment;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for {@link IdempotencyRecord} entries (ERD: idempotency_keys). */
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, String> {

  Optional<IdempotencyRecord> findByPaymentId(UUID paymentId);
}
