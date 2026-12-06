package com.paylink.payment;

import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for {@link IdempotencyRecord} entries (ERD: idempotency_keys). */
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, String> {}
