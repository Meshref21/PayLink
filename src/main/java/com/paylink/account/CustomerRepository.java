package com.paylink.account;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to customers (role-specific child table of users). */
public interface CustomerRepository extends JpaRepository<Customer, UUID> {}
