package com.paylink.catalog;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.paylink.audit.AuditRecorder;
import java.math.BigDecimal;
import java.util.*;

/** Public interface of the Biller Catalog module. Other modules call this only. */
@Service
@Transactional(readOnly = true)
public class BillerCatalogService {
    private final BillerRepository billers;
    private final BillerServiceRepository services;
    private final InputFieldRepository fields;
    private final AuditRecorder auditRecorder;

    public BillerCatalogService(BillerRepository b, BillerServiceRepository s,
            InputFieldRepository f, AuditRecorder auditRecorder) {
        this.billers = b; this.services = s; this.fields = f; this.auditRecorder = auditRecorder;
    }

    /** Active billers only: disabled ones are hidden from customers (FR-7). */
    public List<Biller> listActiveBillers() { return billers.findByActiveTrue(); }
    public List<Biller> listAllBillers() { return billers.findAll(); }

    /** Used by BillerAdapterFactory: ELECTROCO / AQUACO / TOPUPNET. Empty if unknown or disabled. */
    public Optional<Biller> findActiveByCode(String code) {
        return billers.findByCode(code).filter(Biller::isActive);
    }

    public List<BillerService> servicesOf(UUID billerId) {
        return services.findByBillerIdAndActiveTrue(billerId);
    }

    public List<BillerService> allServicesOf(UUID billerId) {
        return services.findByBillerId(billerId);
    }

    public List<InputField> requiredFieldsOf(UUID serviceId) { return fields.findByServiceId(serviceId); }

    @Transactional
    public Biller createBiller(String name, String code, String actor) {
        String cleanName = required(name, "name", 100);
        String cleanCode = required(code, "code", 30).toUpperCase(Locale.ROOT);
        if (billers.findByCode(cleanCode).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Biller code already exists");
        }
        Biller biller = billers.save(new Biller(cleanName, cleanCode));
        record(actor, "BILLER_CREATED", "Created biller " + cleanCode, biller.getId());
        return biller;
    }

    @Transactional
    public Biller updateBiller(UUID id, String name, String code, String actor) {
        Biller biller = requireBiller(id);
        String cleanName = required(name, "name", 100);
        String cleanCode = required(code, "code", 30).toUpperCase(Locale.ROOT);
        billers.findByCode(cleanCode).filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Biller code already exists");
                });
        biller.setName(cleanName);
        biller.setCode(cleanCode);
        record(actor, "BILLER_UPDATED", "Updated biller " + cleanCode, id);
        return biller;
    }

    @Transactional
    public Biller disableBiller(UUID id, String actor) {
        Biller biller = requireBiller(id);
        biller.setActive(false);
        record(actor, "BILLER_DISABLED", "Disabled biller " + biller.getCode(), id);
        return biller;
    }

    @Transactional
    public BillerService createService(UUID billerId, String type, BigDecimal minAmount,
            BigDecimal maxAmount, List<InputFieldSpec> inputFields, String actor) {
        Biller biller = requireBiller(billerId);
        validateService(type, minAmount, maxAmount, inputFields);
        BillerService service = services.save(
                new BillerService(biller, type.trim(), minAmount, maxAmount));
        replaceFields(service, inputFields);
        record(actor, "BILLER_SERVICE_CREATED", "Created " + type.trim() + " service", service.getId());
        return service;
    }

    @Transactional
    public BillerService updateService(UUID id, String type, BigDecimal minAmount,
            BigDecimal maxAmount, List<InputFieldSpec> inputFields, String actor) {
        BillerService service = requireService(id);
        validateService(type, minAmount, maxAmount, inputFields);
        service.setType(type.trim());
        service.setMinAmount(minAmount);
        service.setMaxAmount(maxAmount);
        replaceFields(service, inputFields);
        record(actor, "BILLER_SERVICE_UPDATED", "Updated " + type.trim() + " service", id);
        return service;
    }

    @Transactional
    public BillerService disableService(UUID id, String actor) {
        BillerService service = requireService(id);
        service.setActive(false);
        record(actor, "BILLER_SERVICE_DISABLED", "Disabled " + service.getType() + " service", id);
        return service;
    }

    private void replaceFields(BillerService service, List<InputFieldSpec> specifications) {
        fields.deleteAll(fields.findByServiceId(service.getId()));
        fields.saveAll(specifications.stream()
                .map(spec -> new InputField(service, spec.name().trim(), spec.type().trim(),
                        spec.required(), spec.validationPattern()))
                .toList());
    }

    private void validateService(String type, BigDecimal minAmount, BigDecimal maxAmount,
            List<InputFieldSpec> inputFields) {
        required(type, "type", 30);
        if (!validAmount(minAmount) || !validAmount(maxAmount)
                || minAmount.compareTo(maxAmount) > 0) {
            throw new IllegalArgumentException("Amount limits must be non-negative and minimum must not exceed maximum");
        }
        if (inputFields == null || inputFields.isEmpty()) {
            throw new IllegalArgumentException("At least one input field is required");
        }
        for (InputFieldSpec spec : inputFields) {
            if (spec == null) {
                throw new IllegalArgumentException("Input fields must not be null");
            }
            required(spec.name(), "input field name", 50);
            required(spec.type(), "input field type", 30);
            if (spec.validationPattern() != null && spec.validationPattern().length() > 100) {
                throw new IllegalArgumentException("validationPattern exceeds 100 characters");
            }
        }
        if (inputFields.stream().noneMatch(InputFieldSpec::required)) {
            throw new IllegalArgumentException("At least one input field must be required");
        }
    }

    private boolean validAmount(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return false;
        }
        BigDecimal normalized = amount.stripTrailingZeros();
        return normalized.scale() <= 2 && normalized.precision() - normalized.scale() <= 17;
    }

    private Biller requireBiller(UUID id) {
        return billers.findById(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Biller not found"));
    }

    private BillerService requireService(UUID id) {
        return services.findById(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Biller service not found"));
    }

    private void record(String actor, String action, String reason, UUID entityId) {
        auditRecorder.record("admin:" + actor, action, reason, "BILLER_CATALOG", entityId.toString());
    }

    private String required(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(field + " exceeds " + maxLength + " characters");
        }
        return trimmed;
    }

    public record InputFieldSpec(String name, String type, boolean required, String validationPattern) {}
}
