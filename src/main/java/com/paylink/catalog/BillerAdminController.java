package com.paylink.catalog;

import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.CreateBillerRequest;
import com.paylink.catalog.dto.CreateServiceRequest;
import com.paylink.catalog.dto.InputFieldRequest;
import com.paylink.catalog.dto.InputFieldResponse;
import com.paylink.catalog.dto.ServiceResponse;
import com.paylink.catalog.dto.UpdateBillerRequest;
import com.paylink.catalog.dto.UpdateServiceRequest;
import io.swagger.v3.oas.annotations.Operation;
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
public class BillerAdminController {

  private final BillerAdminService adminService;

  /** Creates the controller backed by {@link BillerAdminService}. */
  public BillerAdminController(BillerAdminService adminService) {
    this.adminService = adminService;
  }

  /** Creates a new biller. */
  @PostMapping("/billers")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create a biller")
  public BillerResponse createBiller(
      @Valid @RequestBody CreateBillerRequest request, @AuthenticationPrincipal Jwt principal) {
    return adminService.createBiller(request, actorOf(principal));
  }

  /** Lists ALL billers including disabled ones (admin console, FR-6). */
  @GetMapping("/billers")
  @Operation(summary = "List all billers, including disabled")
  public List<BillerResponse> listAllBillers() {
    return adminService.listAllBillers();
  }

  /** Updates an existing biller. */
  @PutMapping("/billers/{id}")
  @Operation(summary = "Update a biller")
  public BillerResponse updateBiller(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateBillerRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.updateBiller(id, request, actorOf(principal));
  }

  /** Disables a biller without deleting its row. */
  @PatchMapping("/billers/{id}/disable")
  @Operation(summary = "Disable a biller")
  public BillerResponse disableBiller(
      @PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
    return adminService.disableBiller(id, actorOf(principal));
  }

  /** Re-enables a previously disabled biller. */
  @PatchMapping("/billers/{id}/enable")
  @Operation(summary = "Enable a biller")
  public BillerResponse enableBiller(
      @PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
    return adminService.enableBiller(id, actorOf(principal));
  }

  /** Adds a new service under a biller. */
  @PostMapping("/billers/{id}/services")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Add a service under a biller")
  public ServiceResponse addService(
      @PathVariable UUID id,
      @Valid @RequestBody CreateServiceRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.addService(id, request, actorOf(principal));
  }

  /** Updates an existing biller service. */
  @PutMapping("/services/{id}")
  @Operation(summary = "Update a biller service")
  public ServiceResponse updateService(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateServiceRequest request,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.updateService(id, request, actorOf(principal));
  }

  /** Disables a biller service without deleting its row. */
  @PatchMapping("/services/{id}/disable")
  @Operation(summary = "Disable a biller service")
  public ServiceResponse disableService(
      @PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
    return adminService.disableService(id, actorOf(principal));
  }

  /** Re-enables a previously disabled biller service. */
  @PatchMapping("/services/{id}/enable")
  @Operation(summary = "Enable a biller service")
  public ServiceResponse enableService(
      @PathVariable UUID id, @AuthenticationPrincipal Jwt principal) {
    return adminService.enableService(id, actorOf(principal));
  }

  /** Adds or edits input fields for a biller service. */
  @PutMapping("/services/{id}/input-fields")
  @Operation(summary = "Add or edit input fields of a service")
  public List<InputFieldResponse> updateInputFields(
      @PathVariable UUID id,
      @NotNull @RequestBody List<@Valid InputFieldRequest> requests,
      @AuthenticationPrincipal Jwt principal) {
    return adminService.updateInputFields(id, requests, actorOf(principal));
  }

  private static String actorOf(Jwt principal) {
    return "admin:" + principal.getSubject();
  }
}
