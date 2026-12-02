package com.paylink.account;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to agents (role-specific child table of users). */
public interface AgentRepository extends JpaRepository<Agent, UUID> {

  boolean existsByAgentCode(String agentCode);
}
