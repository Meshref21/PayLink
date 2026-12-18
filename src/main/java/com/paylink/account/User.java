package com.paylink.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Any person using PayLink (ERD: users). The class diagram models Customer/Agent/
 * Admin/SupportEmployee as subclasses; each role keeps role-specific fields in its
 * own child table (JOINED inheritance) while all roles log in the same way
 * (Phase-1 decision).
 *
 * <p>Getters/setters are Lombok-generated ({@code @Data} is deliberately not used on
 * entities: generated equals/hashCode/toString can trigger lazy loading).</p>
 */
@Entity
@Table(name = "users")
@Inheritance(strategy = InheritanceType.JOINED)
@Getter
@Setter
public abstract class User {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /** Lombok skips constructors when an explicit one exists; JPA needs this one. */
  protected User() {}

  @Column(name = "full_name", nullable = false)
  private String fullName;

  @Column(name = "phone_number", nullable = false, unique = true)
  private String phoneNumber;

  @Column(name="email", unique = true)
  private String email;

  @Column(name = "password_hash", nullable = false)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Role role;

  @Enumerated(EnumType.STRING)
  @Column(name = "verification_level", nullable = false, length = 16)
  private VerificationLevel verificationLevel;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private AccountStatus status;

  @Column(name = "national_id", unique = true)
  private String nationalId;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @PrePersist
  void onCreate() {
    createdAt = Instant.now();
    updatedAt = createdAt;
  }

  @PreUpdate
  void onUpdate() {
    updatedAt = Instant.now();
  }

  /** Response of POST /auth/register. Never exposes the password hash. */
  @io.swagger.v3.oas.annotations.media.Schema(description = "Registered user summary")
  public static record RegisterResponse(
      @io.swagger.v3.oas.annotations.media.Schema(
              description = "User UUID",
              example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          UUID id,
      @io.swagger.v3.oas.annotations.media.Schema(
              description = "Full name",
              example = "Test Customer")
          String fullName,
      @io.swagger.v3.oas.annotations.media.Schema(description = "Assigned role", example = "CUSTOMER")
          Role role,
      @io.swagger.v3.oas.annotations.media.Schema(
              description = "Initial verification level",
              example = "BASIC")
          VerificationLevel verificationLevel) {}
}
