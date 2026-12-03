package com.paylink.fees;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FeeRuleRepository extends JpaRepository<FeeRule, UUID> {

    Optional<FeeRule> findByServiceId(UUID serviceId);
}
