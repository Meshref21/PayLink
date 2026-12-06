package com.paylink.payment;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for stored bill inquiries (FR-8). */
public interface BillInquiryRepository extends JpaRepository<BillInquiry, UUID> {}
