package com.paylink.payment;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for payment lifecycle transition history (FR-20). */
public interface PaymentStatusTransitionRepository
    extends JpaRepository<PaymentStatusTransition, UUID> {

  List<PaymentStatusTransition> findByPaymentIdOrderByChangedAtAscIdAsc(UUID paymentId);
}
