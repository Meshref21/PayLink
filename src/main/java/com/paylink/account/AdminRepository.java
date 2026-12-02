package com.paylink.account;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to admins (role-specific child table of users). */
public interface AdminRepository extends JpaRepository<Admin, UUID> {}
