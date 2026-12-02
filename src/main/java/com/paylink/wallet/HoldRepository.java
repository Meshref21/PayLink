package com.paylink.wallet;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to holds (ERD: holds). */
public interface HoldRepository extends JpaRepository<Hold, UUID> {

  Optional<Hold> findByPaymentId(UUID paymentId);
}
