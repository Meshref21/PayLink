package com.paylink.account;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to users (ERD: users). */
public interface UserRepository extends JpaRepository<User, UUID> {

  Optional<User> findByPhoneNumber(String phoneNumber);

  boolean existsByPhoneNumber(String phoneNumber);

  boolean existsByEmail(String email);

}
