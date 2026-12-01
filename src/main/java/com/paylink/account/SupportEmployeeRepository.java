package com.paylink.account;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to support employees (role-specific child table of users). */
public interface SupportEmployeeRepository extends JpaRepository<SupportEmployee, UUID> {}
