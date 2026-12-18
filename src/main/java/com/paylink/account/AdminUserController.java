package com.paylink.account;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Admin endpoint for account administration (FR-2): looks accounts up by phone and
 * upgrades them to the verified level, which raises their daily payment limit
 * (5,000 → 30,000 EGP).
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

  private final VerificationUpgradeService upgradeService;

  /** Creates the controller backed by {@link VerificationUpgradeService}. */
  public AdminUserController(VerificationUpgradeService upgradeService) {
    this.upgradeService = upgradeService;
  }

  /** Response describing an account for the admin console. */
  public record AccountAdminView(
          UUID userId,
          String fullName,
          String phoneNumber,
          String role,
          String verificationLevel,
          String status) {
  }

  /** Looks up an account by phone number so the admin console can offer FR-2. */
  @GetMapping("/users/by-phone/{phoneNumber}")
  @Operation(summary = "Look up an account by phone number (FR-2)")
  public AccountAdminView lookupByPhone(@PathVariable String phoneNumber) {
    return upgradeService.lookupByPhoneNumber(phoneNumber)
        .map(AdminUserController::toView)
        .orElseThrow(() -> new ResponseStatusException(
            HttpStatus.NOT_FOUND, "No account with phone number " + phoneNumber));
  }

  /** Upgrades a customer (or agent) to the verified verification level. */
  @PostMapping("/users/{id}/verify")
  @ResponseStatus(HttpStatus.OK)
  @Operation(summary = "Upgrade a customer or agent to verified (FR-2)")
  public AccountAdminView verify(
      @PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
    User user = upgradeService.upgradeToVerified(id, actorOf(principal));
    return toView(user);
  }

  private static AccountAdminView toView(User user) {
    return new AccountAdminView(
        user.getId(),
        user.getFullName(),
        user.getPhoneNumber(),
        user.getRole().name(),
        user.getVerificationLevel().name(),
        user.getStatus().name());
  }

  private static String actorOf(Jwt principal) {
    return "admin:" + principal.getSubject();
  }
}
