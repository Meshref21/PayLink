package com.paylink.payment;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for {@link Payment} records. */
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

  Optional<Payment> findByReferenceCode(String referenceCode);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Payment p where p.referenceCode = :referenceCode")
  Optional<Payment> findByReferenceCodeForUpdate(@Param("referenceCode") String referenceCode);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from Payment p where p.id = :id")
  Optional<Payment> findByIdForUpdate(@Param("id") UUID id);

  @Query(
      "select coalesce(sum(p.amount), 0) from Payment p"
          + " where p.customer.id = :customerId"
          + " and p.createdAt >= :since"
          + " and p.status not in :excludedStatuses")
  BigDecimal sumCustomerAmountSince(
      @Param("customerId") UUID customerId,
      @Param("since") Instant since,
      @Param("excludedStatuses") Collection<PaymentStatus> excludedStatuses);

  // ---- NEW for the fraud chain ----

  /** Like sumCustomerAmountSince, but leaves out the payment currently being checked. */
  @Query(
      "select coalesce(sum(p.amount), 0) from Payment p"
          + " where p.customer.id = :customerId"
          + " and p.createdAt >= :since"
          + " and p.id <> :excludedPaymentId"
          + " and p.status not in :excludedStatuses")
  BigDecimal sumCustomerAmountSinceExcluding(
      @Param("customerId") UUID customerId,
      @Param("since") Instant since,
      @Param("excludedPaymentId") UUID excludedPaymentId,
      @Param("excludedStatuses") Collection<PaymentStatus> excludedStatuses);

  /** Payments by this customer after {@code since}, leaving out the payment being checked. */
  @Query(
      "select count(p) from Payment p"
          + " where p.customer.id = :customerId"
          + " and p.createdAt > :since"
          + " and p.id <> :excludedPaymentId")
  long countCustomerPaymentsSince(
      @Param("customerId") UUID customerId,
      @Param("since") Instant since,
      @Param("excludedPaymentId") UUID excludedPaymentId);

  // ---- NEW for the Unknown-payment retry scheduler ----

  /** Payments in {@code status} whose planned re-query time has arrived, oldest first. */
  @Query(
      "select p from Payment p"
          + " where p.status = :status"
          + " and p.nextRetryAt is not null and p.nextRetryAt <= :now"
          + " order by p.nextRetryAt")
  List<Payment> findDueForRetry(
      @Param("status") PaymentStatus status, @Param("now") Instant now);

  /** Payments for a biller created in {@code [from, to)} excluding non-submitted statuses. */
  @Query(
      "select p from Payment p"
          + " where p.biller.id = :billerId"
          + " and p.createdAt >= :from"
          + " and p.createdAt < :to"
          + " and p.status not in :excludedStatuses")
  List<Payment> findForReconciliation(
      @Param("billerId") UUID billerId,
      @Param("from") Instant from,
      @Param("to") Instant to,
      @Param("excludedStatuses") Collection<PaymentStatus> excludedStatuses);

  /** All payments created in {@code [from, to)}; the daily report groups them (FR-28). */
  List<Payment> findByCreatedAtBetweenOrderByCreatedAtAsc(Instant from, Instant to);
}