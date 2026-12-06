package com.paylink.account;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to users (ERD: users). */
public interface UserRepository extends JpaRepository<User, UUID> {

  Optional<User> findByPhoneNumber(String phoneNumber);

  boolean existsByPhoneNumber(String phoneNumber);

  boolean existsByEmail(String email);

    /** Request body of POST /auth/login. */
    record LoginRequest(String phoneNumber, String password) {}

  /** Request body of POST /auth/register (FR-1). */
  record RegisterRequest(
      String fullName, String phoneNumber, String email, String password) {}
}
