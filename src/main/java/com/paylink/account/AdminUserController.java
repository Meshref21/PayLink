package com.paylink.account;

import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Accounts and Wallet")
public class AdminUserController {

  private final VerificationUpgradeService upgradeService;

  /** Creates the controller backed by {@link VerificationUpgradeService}. */
  public AdminUserController(VerificationUpgradeService upgradeService) {
    this.upgradeService = upgradeService;
  }

  /** Response describing an account for the admin console. */
  @Schema(description = "Account summary for admin user management")
  public record AccountAdminView(
      @Schema(description = "User UUID", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          UUID userId,
      @Schema(description = "Full name", example = "Test Customer") String fullName,
      @Schema(description = "Phone number", example = "01000000000") String phoneNumber,
      @Schema(description = "Account role", example = "CUSTOMER") String role,
      @Schema(description = "Verification level", example = "VERIFIED") String verificationLevel,
      @Schema(description = "Account status", example = "ACTIVE") String status) {}

  /** Looks up an account by phone number so the admin console can offer FR-2. */
  @GetMapping("/users/by-phone/{phoneNumber}")
  @Operation(
      summary = "Look up an account by phone number",
      description = "Resolves a user account by phone number (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Account found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AccountAdminView.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have ADMIN role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Account not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public AccountAdminView lookupByPhone(
      @Parameter(description = "Registered phone number", example = "01000000000")
          @PathVariable
          String phoneNumber) {
    return upgradeService.lookupByPhoneNumber(phoneNumber)
        .map(AdminUserController::toView)
        .orElseThrow(() -> new ResponseStatusException(
            HttpStatus.NOT_FOUND, "No account with phone number " + phoneNumber));
  }

  /** Upgrades a customer (or agent) to the verified verification level. */
  @PostMapping("/users/{id}/verify")
  @ResponseStatus(HttpStatus.OK)
  @Operation(
      summary = "Upgrade a customer or agent to verified",
      description =
          "Upgrades an account to VERIFIED (raising daily limit to 30000.00 EGP) (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Account verified",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AccountAdminView.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid UUID or account cannot be upgraded",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Missing or invalid JWT",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "403",
        description = "Caller does not have ADMIN role",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public AccountAdminView verify(
      @Parameter(
              description = "User UUID",
              example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
          @PathVariable
          UUID id,
      @AuthenticationPrincipal Jwt principal) {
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
