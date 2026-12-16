package com.paylink.payment;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for customer refund requests (FR-27). */
public interface RefundRequestRepository extends JpaRepository<RefundRequest, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from RefundRequest r where r.id = :id")
  Optional<RefundRequest> findByIdForUpdate(@Param("id") UUID id);

  boolean existsByPayment_IdAndStatus(UUID paymentId, RefundRequestStatus status);

  List<RefundRequest> findByPayment_IdOrderByRequestedAtDesc(UUID paymentId);

  List<RefundRequest> findByStatusOrderByRequestedAtAsc(RefundRequestStatus status);

  List<RefundRequest> findAllByOrderByRequestedAtAsc();
}
