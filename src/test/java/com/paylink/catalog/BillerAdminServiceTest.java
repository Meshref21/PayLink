package com.paylink.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BillerAdminServiceTest {

  private static final String ACTOR = "admin:1";

  @Mock private BillerRepository billers;
  @Mock private BillerServiceRepository services;
  @Mock private InputFieldRepository fields;
  @Mock private AuditRecorder auditRecorder;

  private BillerAdminService service;

  @BeforeEach
  void setUp() {
    service = new BillerAdminService(billers, services, fields, auditRecorder, new BillerMapper());
  }

  @Test
  void listAllBillersIncludesDisabledOnesSortedByName() {
    Biller zeta = new Biller("ZetaNet", "ZETANET");
    zeta.setActive(false);
    Biller alpha = new Biller("AlphaNet", "ALPHANET");
    when(billers.findAll()).thenReturn(List.of(zeta, alpha));

    List<BillerResponse> all = service.listAllBillers();

    assertThat(all).hasSize(2);
    assertThat(all.get(0).name()).isEqualTo("AlphaNet");
    assertThat(all.get(1).name()).isEqualTo("ZetaNet");
    assertThat(all.get(1).active()).isFalse();
  }

  @Test
  void createBillerSavesAndWritesAuditRow() {
    when(billers.findByCode("GASCO")).thenReturn(Optional.empty());
    when(billers.save(any(Biller.class))).thenAnswer(inv -> inv.getArgument(0));

    BillerResponse response =
        service.createBiller(new CreateBillerRequest("GasCo", "GASCO"), ACTOR);

    assertThat(response.name()).isEqualTo("GasCo");
    assertThat(response.code()).isEqualTo("GASCO");
    assertThat(response.active()).isTrue();
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_CREATED"),
            any(String.class),
            eq("BILLER"),
            eq(response.id().toString()));
  }

  @Test
  void createBillerRejectsDuplicateCode() {
    when(billers.findByCode("ELECTROCO"))
        .thenReturn(Optional.of(new Biller("ElectroCo", "ELECTROCO")));

    assertThatThrownBy(
            () -> service.createBiller(new CreateBillerRequest("Electro", "ELECTROCO"), ACTOR))
        .isInstanceOf(DuplicateBillerCodeException.class);

    verify(billers, never()).save(any());
    verify(auditRecorder, never()).record(any(), any(), any(), any(), any());
  }

  @Test
  void updateBillerRenamesAndAudits() {
    Biller existing = new Biller("Old Name", "OLDCO");
    when(billers.findById(existing.getId())).thenReturn(Optional.of(existing));
    when(billers.save(existing)).thenReturn(existing);

    BillerResponse response =
        service.updateBiller(existing.getId(), new UpdateBillerRequest("New Name"), ACTOR);

    assertThat(response.name()).isEqualTo("New Name");
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_UPDATED"),
            any(String.class),
            eq("BILLER"),
            eq(existing.getId().toString()));
  }

  @Test
  void updateMissingBillerThrowsNotFound() {
    UUID id = UUID.randomUUID();
    when(billers.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.updateBiller(id, new UpdateBillerRequest("Name"), ACTOR))
        .isInstanceOf(CatalogNotFoundException.class);
  }

  @Test
  void disableAndEnableBillerToggleActiveWithoutDeleting() {
    Biller existing = new Biller("AquaCo", "AQUACO");
    when(billers.findById(existing.getId())).thenReturn(Optional.of(existing));
    when(billers.save(existing)).thenReturn(existing);

    BillerResponse disabled = service.disableBiller(existing.getId(), ACTOR);
    assertThat(disabled.active()).isFalse();
    verify(billers, never()).delete(any());
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_DISABLED"),
            any(String.class),
            eq("BILLER"),
            eq(existing.getId().toString()));

    BillerResponse enabled = service.enableBiller(existing.getId(), ACTOR);
    assertThat(enabled.active()).isTrue();
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_ENABLED"),
            any(String.class),
            eq("BILLER"),
            eq(existing.getId().toString()));
  }

  @Test
  void addServiceCreatesServiceAndAudits() {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    when(billers.findById(biller.getId())).thenReturn(Optional.of(biller));
    when(services.save(any(BillerService.class))).thenAnswer(inv -> inv.getArgument(0));

    ServiceResponse response =
        service.addService(
            biller.getId(),
            new CreateServiceRequest("ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("100.00")),
            ACTOR);

    assertThat(response.billerId()).isEqualTo(biller.getId());
    assertThat(response.type()).isEqualTo("ELECTRICITY");
    assertThat(response.minAmount()).isEqualByComparingTo("5.00");
    assertThat(response.maxAmount()).isEqualByComparingTo("100.00");
    assertThat(response.active()).isTrue();
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_SERVICE_CREATED"),
            any(String.class),
            eq("BILLER_SERVICE"),
            eq(response.id().toString()));
  }

  @Test
  void addServiceRejectsMinGreaterThanMax() {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    when(billers.findById(biller.getId())).thenReturn(Optional.of(biller));

    assertThatThrownBy(
            () ->
                service.addService(
                    biller.getId(),
                    new CreateServiceRequest(
                        "ELECTRICITY", new BigDecimal("200.00"), new BigDecimal("50.00")),
                    ACTOR))
        .isInstanceOf(IllegalArgumentException.class);

    verify(services, never()).save(any());
  }

  @Test
  void updateServiceUpdatesFieldsAndAudits() {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    BillerService svc =
        new BillerService(
            biller, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("100.00"));
    when(services.findById(svc.getId())).thenReturn(Optional.of(svc));
    when(services.save(svc)).thenReturn(svc);
    when(fields.findByServiceId(svc.getId())).thenReturn(List.of());

    ServiceResponse response =
        service.updateService(
            svc.getId(),
            new UpdateServiceRequest("PREPAID_ELECTRICITY", new BigDecimal("10.00"), new BigDecimal("500.00")),
            ACTOR);

    assertThat(response.type()).isEqualTo("PREPAID_ELECTRICITY");
    assertThat(response.minAmount()).isEqualByComparingTo("10.00");
    assertThat(response.maxAmount()).isEqualByComparingTo("500.00");
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_SERVICE_UPDATED"),
            any(String.class),
            eq("BILLER_SERVICE"),
            eq(svc.getId().toString()));
  }

  @Test
  void disableServiceSetsInactiveAndAudits() {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    BillerService svc =
        new BillerService(
            biller, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("100.00"));
    when(services.findById(svc.getId())).thenReturn(Optional.of(svc));
    when(services.save(svc)).thenReturn(svc);
    when(fields.findByServiceId(svc.getId())).thenReturn(List.of());

    ServiceResponse response = service.disableService(svc.getId(), ACTOR);

    assertThat(response.active()).isFalse();
    verify(services, never()).delete(any());
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("BILLER_SERVICE_DISABLED"),
            any(String.class),
            eq("BILLER_SERVICE"),
            eq(svc.getId().toString()));
  }

  @Test
  void updateInputFieldsEditsExistingAndAddsNewAndAudits() {
    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    BillerService svc =
        new BillerService(
            biller, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("100.00"));
    InputField existing = new InputField(svc, "meterNumber", "TEXT", true, "^[0-9]{8}$");

    when(services.findById(svc.getId())).thenReturn(Optional.of(svc));
    when(fields.findByServiceId(svc.getId())).thenReturn(List.of(existing));
    when(fields.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

    List<InputFieldResponse> result =
        service.updateInputFields(
            svc.getId(),
            List.of(
                new InputFieldRequest("meterNumber", "NUMBER", false, "^[0-9]{10}$"),
                new InputFieldRequest("regionCode", "TEXT", true, "^[A-Z]{2}$")),
            ACTOR);

    assertThat(result).hasSize(2);
    assertThat(existing.getType()).isEqualTo("NUMBER");
    assertThat(existing.isRequired()).isFalse();
    assertThat(existing.getValidationPattern()).isEqualTo("^[0-9]{10}$");
    verify(fields, never()).delete(any());
    verify(auditRecorder)
        .record(
            eq(ACTOR),
            eq("INPUT_FIELDS_UPDATED"),
            any(String.class),
            eq("BILLER_SERVICE"),
            eq(svc.getId().toString()));
  }
}
