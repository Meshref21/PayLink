package com.paylink;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin endpoints for runtime configuration (FR-24): view and update fee, limit,
 * promotion and retry values without redeploying. Changes are audited (FR-25) and
 * take effect immediately because {@link ConfigService} reads the table per call.
 */
@RestController
@RequestMapping("/api/admin/config")
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminConfigController {

  /** Request body for updating one setting's value. */
  public record UpdateConfigRequest(
          @NotBlank @Size(max = 255) String value) {
  }

  private final ConfigAdminService configAdminService;

  /** Creates the controller backed by {@link ConfigAdminService}. */
  public AdminConfigController(ConfigAdminService configAdminService) {
    this.configAdminService = configAdminService;
  }

  /** Lists every configuration setting (keys seeded by the migrations). */
  @GetMapping
  @Operation(summary = "List all configuration settings (FR-24)")
  public List<ConfigAdminService.ConfigSettingView> listSettings() {
    return configAdminService.listAll();
  }

  /** Updates one setting's value; takes effect on the next read, no redeploy. */
  @PutMapping("/{key}")
  @Operation(summary = "Update one configuration setting (FR-24)")
  public ConfigAdminService.ConfigSettingView updateSetting(
      @PathVariable String key,
      @Valid @RequestBody UpdateConfigRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return configAdminService.update(key, request.value(), actorOf(principal));
  }

  private static String actorOf(Jwt principal) {
    return "admin:" + principal.getSubject();
  }
}
