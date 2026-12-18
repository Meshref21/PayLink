package com.paylink.catalog;

import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.CreateBillerRequest;
import com.paylink.catalog.dto.CreateServiceRequest;
import com.paylink.catalog.dto.InputFieldRequest;
import com.paylink.catalog.dto.InputFieldResponse;
import com.paylink.catalog.dto.ServiceResponse;
import com.paylink.catalog.dto.UpdateBillerRequest;
import com.paylink.catalog.dto.UpdateServiceRequest;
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
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin endpoints for managing billers, services, and input fields (FR-6). */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Validated
@Tag(name = "Biller Catalog")
public class BillerAdminController {

  private final BillerAdminService adminService;

  /** Creates the controller backed by {@link BillerAdminService}. */
  public BillerAdminController(BillerAdminService adminService) {
    this.adminService = adminService;
  }

  /** Creates a new biller. */
  @PostMapping("/billers")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Create a biller",
      description = "Creates a new active biller with a unique code (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Biller created",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BillerResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Validation error",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "409",
        description = "Biller code already exists",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public BillerResponse createBiller(
      @Valid @RequestBody CreateBillerRequest request, @AuthenticationPrincipal Jwt principal) {
    return adminService.createBiller(request, actorOf(principal));
  }

  /** Lists ALL billers including disabled ones (admin console, FR-6). */
  @GetMapping("/billers")
  @Operation(
      summary = "List all billers, including disabled",
      description = "Returns all billers regardless of active status (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "All billers returned",
        content =
            @Content(
                mediaType = "application/json",
                array = @ArraySchema(schema = @Schema(implementation = BillerResponse.class)))),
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
  public List<BillerResponse> listAllBillers() {
    return adminService.listAllBillers();
  }

  /** Updates an existing biller. */
  @PutMapping("/billers/{id}")
  @Operation(
      summary = "Update a biller",
      description = "Updates the display name of an existing biller (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Biller updated",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BillerResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Validation error or invalid UUID",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Biller not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public BillerResponse updateBiller(
      @Parameter(
              description = "Biller UUID",
              example = "10000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @Valid @RequestBody UpdateBillerRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.updateBiller(id, request, actorOf(principal));
  }

  /** Disables a biller without deleting its row. */
  @PatchMapping("/billers/{id}/disable")
  @Operation(
      summary = "Disable a biller",
      description = "Soft-disables a biller so it is hidden from customers (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Biller disabled",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BillerResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid UUID",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Biller not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public BillerResponse disableBiller(
      @Parameter(
              description = "Biller UUID",
              example = "10000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.disableBiller(id, actorOf(principal));
  }

  /** Re-enables a previously disabled biller. */
  @PatchMapping("/billers/{id}/enable")
  @Operation(
      summary = "Enable a biller",
      description = "Re-enables a disabled biller (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Biller enabled",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = BillerResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid UUID",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Biller not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public BillerResponse enableBiller(
      @Parameter(
              description = "Biller UUID",
              example = "10000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.enableBiller(id, actorOf(principal));
  }

  /** Adds a new service under a biller. */
  @PostMapping("/billers/{id}/services")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Add a service under a biller",
      description =
          "Creates a new service with positive minAmount <= maxAmount in EGP (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "201",
        description = "Service created",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ServiceResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Validation error or minAmount > maxAmount",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Biller not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public ServiceResponse addService(
      @Parameter(
              description = "Biller UUID",
              example = "10000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @Valid @RequestBody CreateServiceRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.addService(id, request, actorOf(principal));
  }

  /** Updates an existing biller service. */
  @PutMapping("/services/{id}")
  @Operation(
      summary = "Update a biller service",
      description = "Updates service type and EGP min/max limits (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Service updated",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ServiceResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Validation error or minAmount > maxAmount",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Service not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public ServiceResponse updateService(
      @Parameter(
              description = "Service UUID",
              example = "20000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @Valid @RequestBody UpdateServiceRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.updateService(id, request, actorOf(principal));
  }

  /** Disables a biller service without deleting its row. */
  @PatchMapping("/services/{id}/disable")
  @Operation(
      summary = "Disable a biller service",
      description = "Soft-disables a biller service (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Service disabled",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ServiceResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid UUID",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Service not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public ServiceResponse disableService(
      @Parameter(
              description = "Service UUID",
              example = "20000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.disableService(id, actorOf(principal));
  }

  /** Re-enables a previously disabled biller service. */
  @PatchMapping("/services/{id}/enable")
  @Operation(
      summary = "Enable a biller service",
      description = "Re-enables a disabled biller service (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Service enabled",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ServiceResponse.class))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid UUID",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Service not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public ServiceResponse enableService(
      @Parameter(
              description = "Service UUID",
              example = "20000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.enableService(id, actorOf(principal));
  }

  /** Adds or edits input fields for a biller service. */
  @PutMapping("/services/{id}/input-fields")
  @Operation(
      summary = "Add or edit input fields of a service",
      description = "Upserts service input fields matched by unique field name (ADMIN only).")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Input fields updated",
        content =
            @Content(
                mediaType = "application/json",
                array = @ArraySchema(schema = @Schema(implementation = InputFieldResponse.class)))),
    @ApiResponse(
        responseCode = "400",
        description = "Validation error or duplicate field name",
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
                schema = @Schema(implementation = ErrorResponse.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Service not found",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public List<InputFieldResponse> updateInputFields(
      @Parameter(
              description = "Service UUID",
              example = "20000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id,
      @NotNull @RequestBody List<@Valid InputFieldRequest> requests,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.updateInputFields(id, requests, actorOf(principal));
  }

  private static String actorOf(Jwt principal) {
    return "admin:" + principal.getSubject();
  }
}
