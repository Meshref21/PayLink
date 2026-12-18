package com.paylink.catalog;

import com.paylink.audit.AuditRecorder;
import com.paylink.catalog.dto.BillerResponse;
import com.paylink.catalog.dto.CreateBillerRequest;
import com.paylink.catalog.dto.CreateServiceRequest;
import com.paylink.catalog.dto.InputFieldRequest;
import com.paylink.catalog.dto.InputFieldResponse;
import com.paylink.catalog.dto.ServiceResponse;
import com.paylink.catalog.dto.UpdateBillerRequest;
import com.paylink.catalog.dto.UpdateServiceRequest;
import com.paylink.exceptions.CatalogNotFoundException;
import com.paylink.exceptions.DuplicateBillerCodeException;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Comparator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin business logic for managing the biller catalog (FR-6, FR-25). */
@Service
@Transactional
public class BillerAdminService {

  private final BillerRepository billers;
  private final BillerServiceRepository services;
  private final InputFieldRepository fields;
  private final AuditRecorder auditRecorder;
  private final BillerMapper mapper;

  /** Creates the service with required repositories, audit recorder, and mapper. */
  public BillerAdminService(
      BillerRepository billers,
      BillerServiceRepository services,
      InputFieldRepository fields,
      AuditRecorder auditRecorder,
      BillerMapper mapper) {
    this.billers = billers;
    this.services = services;
    this.fields = fields;
    this.auditRecorder = auditRecorder;
    this.mapper = mapper;
  }

  /** Creates a new biller after verifying code uniqueness. */
  public BillerResponse createBiller(CreateBillerRequest request, String actor) {
    String code = request.code().trim();
    if (billers.findByCode(code).isPresent()) {
      throw new DuplicateBillerCodeException("Biller code already exists: " + code);
    }
    Biller saved = billers.save(new Biller(request.name().trim(), code));
    auditRecorder.record(
        actor, "BILLER_CREATED", "Created biller " + code, "BILLER", saved.getId().toString());
    return mapper.toBillerResponse(saved);
  }

  /** All billers including disabled ones, for the admin console (FR-6). */
  @Transactional(readOnly = true)
  public List<BillerResponse> listAllBillers() {
    return billers.findAll().stream()
        .sorted(Comparator.comparing(Biller::getName))
        .map(mapper::toBillerResponse)
        .toList();
  }

  /** Updates an existing biller's name. */
  public BillerResponse updateBiller(UUID billerId, UpdateBillerRequest request, String actor) {
    Biller biller = findBiller(billerId);
    biller.setName(request.name().trim());
    Biller saved = billers.save(biller);
    auditRecorder.record(
        actor,
        "BILLER_UPDATED",
        "Updated biller " + biller.getCode(),
        "BILLER",
        saved.getId().toString());
    return mapper.toBillerResponse(saved);
  }

  /** Soft-disables a biller (sets {@code active = false}). */
  public BillerResponse disableBiller(UUID billerId, String actor) {
    return setBillerActive(billerId, false, "BILLER_DISABLED", "Disabled biller ", actor);
  }

  /** Re-enables a biller (sets {@code active = true}). */
  public BillerResponse enableBiller(UUID billerId, String actor) {
    return setBillerActive(billerId, true, "BILLER_ENABLED", "Enabled biller ", actor);
  }

  /** Adds a new service under an existing biller. */
  public ServiceResponse addService(UUID billerId, CreateServiceRequest request, String actor) {
    Biller biller = findBiller(billerId);
    Money[] range = validateAmountRange(request.minAmount(), request.maxAmount());
    BillerService service =
        new BillerService(
            biller, request.type().trim(), range[0].amount(), range[1].amount());
    BillerService saved = services.save(service);
    auditRecorder.record(
        actor,
        "BILLER_SERVICE_CREATED",
        "Added service " + saved.getType() + " to " + biller.getCode(),
        "BILLER_SERVICE",
        saved.getId().toString());
    return mapper.toServiceResponse(saved, List.of());
  }

  /** Updates an existing biller service's type and min/max amount limits. */
  public ServiceResponse updateService(UUID serviceId, UpdateServiceRequest request, String actor) {
    BillerService service = findService(serviceId);
    Money[] range = validateAmountRange(request.minAmount(), request.maxAmount());
    service.setType(request.type().trim());
    service.setMinAmount(range[0].amount());
    service.setMaxAmount(range[1].amount());
    BillerService saved = services.save(service);
    auditRecorder.record(
        actor,
        "BILLER_SERVICE_UPDATED",
        "Updated service " + saved.getType(),
        "BILLER_SERVICE",
        saved.getId().toString());
    return mapper.toServiceResponse(saved, fields.findByServiceId(saved.getId()));
  }

  /** Soft-disables a biller service (sets {@code active = false}). */
  public ServiceResponse disableService(UUID serviceId, String actor) {
    return setServiceActive(serviceId, false, "BILLER_SERVICE_DISABLED", "Disabled service ", actor);
  }

  /** Re-enables a biller service (sets {@code active = true}). */
  public ServiceResponse enableService(UUID serviceId, String actor) {
    return setServiceActive(serviceId, true, "BILLER_SERVICE_ENABLED", "Enabled service ", actor);
  }

  /** Adds new input fields or edits existing ones (matched by name) for a service. */
  public List<InputFieldResponse> updateInputFields(
      UUID serviceId, List<InputFieldRequest> requests, String actor) {
    BillerService service = findService(serviceId);
    Map<String, InputField> existingByName = new LinkedHashMap<>();
    for (InputField field : fields.findByServiceId(serviceId)) {
      existingByName.put(field.getName(), field);
    }

    Set<String> seenNames = new HashSet<>();
    List<InputField> toSave = new ArrayList<>();
    for (InputFieldRequest req : requests) {
      String name = req.name().trim();
      if (!seenNames.add(name)) {
        throw new IllegalArgumentException("Duplicate input field name: " + name);
      }
      InputField field = existingByName.get(name);
      if (field == null) {
        field =
            new InputField(
                service, name, req.type().trim(), req.required(), req.validationPattern());
      } else {
        field.setType(req.type().trim());
        field.setRequired(req.required());
        field.setValidationPattern(req.validationPattern());
      }
      toSave.add(field);
    }

    List<InputField> saved = fields.saveAll(toSave);
    auditRecorder.record(
        actor,
        "INPUT_FIELDS_UPDATED",
        "Updated input fields for service " + service.getType(),
        "BILLER_SERVICE",
        service.getId().toString());
    return saved.stream().map(mapper::toInputFieldResponse).toList();
  }

  private BillerResponse setBillerActive(
      UUID billerId, boolean active, String action, String whyPrefix, String actor) {
    Biller biller = findBiller(billerId);
    biller.setActive(active);
    Biller saved = billers.save(biller);
    auditRecorder.record(
        actor,
        action,
        whyPrefix + biller.getCode(),
        "BILLER",
        saved.getId().toString());
    return mapper.toBillerResponse(saved);
  }

  private ServiceResponse setServiceActive(
      UUID serviceId, boolean active, String action, String whyPrefix, String actor) {
    BillerService service = findService(serviceId);
    service.setActive(active);
    BillerService saved = services.save(service);
    auditRecorder.record(
        actor,
        action,
        whyPrefix + saved.getType(),
        "BILLER_SERVICE",
        saved.getId().toString());
    return mapper.toServiceResponse(saved, fields.findByServiceId(saved.getId()));
  }

  private Biller findBiller(UUID billerId) {
    return billers
        .findById(billerId)
        .orElseThrow(() -> new CatalogNotFoundException("Biller not found: " + billerId));
  }

  private BillerService findService(UUID serviceId) {
    return services
        .findById(serviceId)
        .orElseThrow(
            () -> new CatalogNotFoundException("Biller service not found: " + serviceId));
  }

  private static Money[] validateAmountRange(BigDecimal minAmount, BigDecimal maxAmount) {
    Money min = Money.of(minAmount, Money.EGP);
    Money max = Money.of(maxAmount, Money.EGP);
    if (!min.isPositive() || !max.isPositive()) {
      throw new IllegalArgumentException("Amounts must be positive");
    }
    if (min.isGreaterThan(max)) {
      throw new IllegalArgumentException("minAmount must not exceed maxAmount");
    }
    return new Money[] {min, max};
  }
}
