package com.paylink.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface BillerServiceRepository extends JpaRepository<BillerService, UUID> {
    List<BillerService> findByBillerIdAndActiveTrue(UUID billerId);
    List<BillerService> findByBillerId(UUID billerId);
}
