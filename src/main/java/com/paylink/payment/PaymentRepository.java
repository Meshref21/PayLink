package com.paylink.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for {@link Payment} records. */
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

  Optional<Payment> findByReferenceCode(String referenceCode);

  @Query(
      "select coalesce(sum(p.amount), 0) from Payment p"
          + " where p.customer.id = :customerId"
          + " and p.createdAt >= :since"
          + " and p.status not in :excludedStatuses")
  BigDecimal sumCustomerAmountSince(
      @Param("customerId") UUID customerId,
      @Param("since") Instant since,
      @Param("excludedStatuses") Collection<PaymentStatus> excludedStatuses);
}
