package com.paylink.catalog;

import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.ServiceResponse;
import com.paylink.exceptions.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer-facing read-only catalog endpoints (FR-7). */
@RestController
@RequestMapping("/api/billers")
@Tag(name = "Biller Catalog")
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
  @Operation(
      summary = "List active billers",
      description = "Returns all active billers visible to authenticated users.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Active billers returned",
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
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public List<BillerResponse> listActiveBillers() {
    return catalogService.listActiveBillers().stream().map(mapper::toBillerResponse).toList();
  }

  /** Lists active services and their input fields for an active biller. */
  @GetMapping("/{id}/services")
  @Operation(
      summary = "List active services and input fields for a biller",
      description =
          "Returns active services, min/max EGP limits, and required input fields for an active "
              + "biller.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Active services returned",
        content =
            @Content(
                mediaType = "application/json",
                array = @ArraySchema(schema = @Schema(implementation = ServiceResponse.class)))),
    @ApiResponse(
        responseCode = "400",
        description = "Invalid biller UUID",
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
        responseCode = "404",
        description = "Biller not found or inactive",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class)))
  })
  public List<ServiceResponse> listActiveServices(
      @Parameter(
              description = "Biller UUID",
              example = "10000000-0000-0000-0000-000000000001")
          @PathVariable
          UUID id) {
    Biller biller = catalogService.requireActiveById(id);
    return catalogService.servicesOf(biller.getId()).stream()
        .map(
            service ->
                mapper.toServiceResponse(service, catalogService.requiredFieldsOf(service.getId())))
        .toList();
  }
}
