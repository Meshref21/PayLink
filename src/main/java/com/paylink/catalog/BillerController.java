package com.paylink.catalog;

import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.ServiceResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer-facing read-only catalog endpoints (FR-7). */
@RestController
@RequestMapping("/api/billers")
public class BillerController {

  private final BillerCatalogService catalogService;
  private final BillerMapper mapper;

  /** Creates the controller backed by {@link BillerCatalogService}. */
  public BillerController(BillerCatalogService catalogService, BillerMapper mapper) {
    this.catalogService = catalogService;
    this.mapper = mapper;
  }

  /** Lists active billers visible to logged-in users. */
  @GetMapping
  @Operation(summary = "List active billers")
  public List<BillerResponse> listActiveBillers() {
    return catalogService.listActiveBillers().stream().map(mapper::toBillerResponse).toList();
  }

  /** Lists active services and their input fields for an active biller. */
  @GetMapping("/{id}/services")
  @Operation(summary = "List active services and input fields for a biller")
  public List<ServiceResponse> listActiveServices(@PathVariable UUID id) {
    Biller biller = catalogService.requireActiveById(id);
    return catalogService.servicesOf(biller.getId()).stream()
        .map(
            service ->
                mapper.toServiceResponse(service, catalogService.requiredFieldsOf(service.getId())))
        .toList();
  }
}
