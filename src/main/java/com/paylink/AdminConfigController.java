package com.paylink;

import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
@Tag(name = "Fees")
public class AdminConfigController {

  /** Request body for updating one setting's value. */
  @Schema(description = "Updated configuration value payload")
  public record UpdateConfigRequest(
      @Schema(description = "New setting value", example = "5.00")
          @NotBlank
          @Size(max = 255)
          String value) {}

  private final ConfigAdminService configAdminService;

  /** Creates the controller backed by {@link ConfigAdminService}. */
  public AdminConfigController(ConfigAdminService configAdminService) {
    this.configAdminService = configAdminService;
  }

  /** Lists every configuration setting (keys seeded by the migrations). */
  @GetMapping
  @Operation(
      summary = "List all configuration settings",
      description = "Lists all runtime fee, limit, promotion, and retry settings (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Configuration settings returned",
        content =
            @Content(
                mediaType = "application/json",
                array =
                    @ArraySchema(
                        schema =
                            @Schema(
                                implementation = ConfigAdminService.ConfigSettingView.class)))),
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
  public List<ConfigAdminService.ConfigSettingView> listSettings() {
    return configAdminService.listAll();
  }

  /** Updates one setting's value; takes effect on the next read, no redeploy. */
  @PutMapping("/{key}")
  @Operation(
      summary = "Update one configuration setting",
      description =
          "Updates an existing configuration setting in place and records an audit entry "
              + "(ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Setting updated",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ConfigAdminService.ConfigSettingView.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Unknown configuration key or invalid value",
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
  public ConfigAdminService.ConfigSettingView updateSetting(
      @Parameter(description = "Configuration setting key", example = "limit.payment.min")
          @PathVariable
          String key,
      @Valid @RequestBody UpdateConfigRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return configAdminService.update(key, request.value(), actorOf(principal));
  }

  private static String actorOf(Jwt principal) {
    return "admin:" + principal.getSubject();
  }
}
