package com.paylink.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Customer/agent catalog reads and admin biller/service management (FR-6 and FR-7). */
@RestController
public class BillerCatalogController {

    private final BillerCatalogService catalog;

    public BillerCatalogController(BillerCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/billers")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")
    public List<BillerView> customerBillers() {
        return catalog.listActiveBillers().stream().map(biller -> toView(biller, false)).toList();
    }

    @GetMapping("/admin/billers")
    @PreAuthorize("hasRole('ADMIN')")
    public List<BillerView> adminBillers() {
        return catalog.listAllBillers().stream().map(biller -> toView(biller, true)).toList();
    }

    @PostMapping("/admin/billers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public BillerView createBiller(
            @RequestBody BillerRequest request, @AuthenticationPrincipal Jwt principal) {
        return toView(catalog.createBiller(request.name(), request.code(), principal.getSubject()), true);
    }

    @PutMapping("/admin/billers/{billerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public BillerView updateBiller(
            @PathVariable UUID billerId, @RequestBody BillerRequest request,
            @AuthenticationPrincipal Jwt principal) {
        return toView(catalog.updateBiller(
                billerId, request.name(), request.code(), principal.getSubject()), true);
    }

    @DeleteMapping("/admin/billers/{billerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public BillerView disableBiller(
            @PathVariable UUID billerId, @AuthenticationPrincipal Jwt principal) {
        return toView(catalog.disableBiller(billerId, principal.getSubject()), true);
    }

    @PostMapping("/admin/billers/{billerId}/services")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceView createService(
            @PathVariable UUID billerId, @RequestBody ServiceRequest request,
            @AuthenticationPrincipal Jwt principal) {
        BillerService service = catalog.createService(
                billerId, request.type(), request.minAmount(), request.maxAmount(),
                toSpecs(request.inputFields()), principal.getSubject());
        return toView(service);
    }

    @PutMapping("/admin/services/{serviceId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceView updateService(
            @PathVariable UUID serviceId, @RequestBody ServiceRequest request,
            @AuthenticationPrincipal Jwt principal) {
        BillerService service = catalog.updateService(
                serviceId, request.type(), request.minAmount(), request.maxAmount(),
                toSpecs(request.inputFields()), principal.getSubject());
        return toView(service);
    }

    @DeleteMapping("/admin/services/{serviceId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ServiceView disableService(
            @PathVariable UUID serviceId, @AuthenticationPrincipal Jwt principal) {
        return toView(catalog.disableService(serviceId, principal.getSubject()));
    }

    private BillerView toView(Biller biller, boolean includeDisabledServices) {
        List<BillerService> billerServices = includeDisabledServices
                ? catalog.allServicesOf(biller.getId())
                : catalog.servicesOf(biller.getId());
        return new BillerView(
                biller.getId(), biller.getName(), biller.getCode(), biller.isActive(),
                billerServices.stream().map(this::toView).toList());
    }

    private ServiceView toView(BillerService service) {
        List<InputFieldView> inputFields = catalog.requiredFieldsOf(service.getId()).stream()
                .map(field -> new InputFieldView(field.getId(), field.getName(), field.getType(),
                        field.isRequired(), field.getValidationPattern()))
                .toList();
        return new ServiceView(service.getId(), service.getType(), service.getMinAmount(),
                service.getMaxAmount(), service.isActive(), inputFields);
    }

    private List<BillerCatalogService.InputFieldSpec> toSpecs(List<InputFieldRequest> inputFields) {
        return inputFields == null ? null : inputFields.stream()
                .map(field -> field == null ? null : new BillerCatalogService.InputFieldSpec(
                        field.name(), field.type(), field.required(), field.validationPattern()))
                .toList();
    }

    public record BillerRequest(String name, String code) {}

    public record ServiceRequest(
            String type, BigDecimal minAmount, BigDecimal maxAmount, List<InputFieldRequest> inputFields) {}

    public record InputFieldRequest(
            String name, String type, boolean required, String validationPattern) {}

    public record BillerView(
            UUID id, String name, String code, boolean active, List<ServiceView> services) {}

    public record ServiceView(
            UUID id, String type, BigDecimal minAmount, BigDecimal maxAmount,
            boolean active, List<InputFieldView> inputFields) {}

    public record InputFieldView(
            UUID id, String name, String type, boolean required, String validationPattern) {}
}
