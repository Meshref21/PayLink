package com.paylink.wallet;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Access to holds (ERD: holds). */
public interface HoldRepository extends JpaRepository<Hold, UUID> {

  Optional<Hold> findByPaymentId(UUID paymentId);

  @Query("select h.wallet.id from Hold h where h.id = :holdId")
  Optional<UUID> findWalletIdById(@Param("holdId") UUID holdId);
}
