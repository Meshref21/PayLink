package com.paylink.account;

import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin endpoint for account administration (FR-2): upgrades a customer to the
 * verified level, which raises their daily payment limit (5,000 → 30,000 EGP).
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

  /** Response describing the account after the upgrade. */
  public record VerificationLevelResponse(
          UUID userId, String role, String verificationLevel) {
  }

  /** Upgrades a customer (or agent) to the verified verification level. */
  @PostMapping("/users/{id}/verify")
  @ResponseStatus(HttpStatus.OK)
  @Operation(summary = "Upgrade a customer or agent to verified (FR-2)")
  public VerificationLevelResponse verify(
      @PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
    User user = upgradeService.upgradeToVerified(id, actorOf(principal));
    return new VerificationLevelResponse(
        user.getId(), user.getRole().name(), user.getVerificationLevel().name());
  }

  private static String actorOf(Jwt principal) {
    return "admin:" + principal.getSubject();
  }
}
