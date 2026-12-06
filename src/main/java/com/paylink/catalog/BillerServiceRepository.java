package com.paylink.catalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillerServiceRepository extends JpaRepository<BillerService, UUID> {
    List<BillerService> findByBillerIdAndActiveTrue(UUID billerId);

    @Query("select s from BillerService s join fetch s.biller where s.id = :serviceId")
    Optional<BillerService> findByIdWithBiller(@Param("serviceId") UUID serviceId);
}
