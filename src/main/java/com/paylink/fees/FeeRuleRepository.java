package com.paylink.fees;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for {@link FeeRule} entities. */
public interface FeeRuleRepository extends JpaRepository<FeeRule, UUID> {

    @EntityGraph(attributePaths = {"service", "service.biller"})
    Optional<FeeRule> findByServiceId(UUID serviceId);
}
