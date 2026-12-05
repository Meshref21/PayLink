package com.paylink.catalog;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.paylink.audit.AuditRecorder;

import static org.assertj.core.api.Assertions.assertThat;

class BillerCatalogServiceTest {

    private final BillerRepository billers = Mockito.mock(BillerRepository.class);
    private final BillerServiceRepository services = Mockito.mock(BillerServiceRepository.class);
    private final InputFieldRepository fields = Mockito.mock(InputFieldRepository.class);
    private final AuditRecorder auditRecorder = Mockito.mock(AuditRecorder.class);
    private final BillerCatalogService catalog =
            new BillerCatalogService(billers, services, fields, auditRecorder);

    @Test
    void listActiveBillersDelegatesToActiveQuery() {
        Biller electro = new Biller("ElectroCo", "ELECTROCO");
        Mockito.when(billers.findByActiveTrue()).thenReturn(List.of(electro));

        assertThat(catalog.listActiveBillers()).containsExactly(electro);
    }

    @Test
    void findActiveByCodeReturnsActiveBiller() {
        Biller electro = new Biller("ElectroCo", "ELECTROCO");
        Mockito.when(billers.findByCode("ELECTROCO")).thenReturn(Optional.of(electro));

        assertThat(catalog.findActiveByCode("ELECTROCO")).contains(electro);
    }

    @Test
    void findActiveByCodeHidesDisabledBiller() {
        Biller aqua = new Biller("AquaCo", "AQUACO");
        aqua.setActive(false);
        Mockito.when(billers.findByCode("AQUACO")).thenReturn(Optional.of(aqua));

        assertThat(catalog.findActiveByCode("AQUACO")).isEmpty();
    }

    @Test
    void findActiveByCodeIsEmptyForUnknownCode() {
        Mockito.when(billers.findByCode("NOPE")).thenReturn(Optional.empty());

        assertThat(catalog.findActiveByCode("NOPE")).isEmpty();
    }

    @Test
    void servicesOfReturnsOnlyActiveServicesOfThatBiller() {
        Biller electro = new Biller("ElectroCo", "ELECTROCO");
        BillerService svc = new BillerService(electro, "ELECTRICITY",
                new BigDecimal("5.00"), new BigDecimal("10000.00"));
        Mockito.when(services.findByBillerIdAndActiveTrue(electro.getId())).thenReturn(List.of(svc));

        assertThat(catalog.servicesOf(electro.getId())).containsExactly(svc);
    }

    @Test
    void requiredFieldsOfReturnsTheServiceFields() {
        UUID serviceId = UUID.randomUUID();
        InputField meter = new InputField(null, "meterNumber", "TEXT", true, null);
        Mockito.when(fields.findByServiceId(serviceId)).thenReturn(List.of(meter));

        assertThat(catalog.requiredFieldsOf(serviceId)).containsExactly(meter);
    }

    @Test
    void createBillerNormalizesCodeAndAuditsTheChange() {
        Mockito.when(billers.save(Mockito.any(Biller.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Biller created = catalog.createBiller(" New Biller ", "newbiller", "admin-id");

        assertThat(created.getName()).isEqualTo("New Biller");
        assertThat(created.getCode()).isEqualTo("NEWBILLER");
        Mockito.verify(auditRecorder).record(
                "admin:admin-id", "BILLER_CREATED", "Created biller NEWBILLER",
                "BILLER_CATALOG", created.getId().toString());
    }

    @Test
    void createServicePersistsInputFieldsAndAuditsTheChange() {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");
        Mockito.when(billers.findById(biller.getId())).thenReturn(Optional.of(biller));
        Mockito.when(services.save(Mockito.any(BillerService.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        Mockito.when(fields.findByServiceId(Mockito.any(UUID.class))).thenReturn(List.of());
        var field = new BillerCatalogService.InputFieldSpec(
                " meterNumber ", "TEXT", true, "^[0-9]{8,12}$");

        BillerService created = catalog.createService(
                biller.getId(), "ELECTRICITY", new BigDecimal("5.00"),
                new BigDecimal("10000.00"), List.of(field), "admin-id");

        Mockito.verify(fields).saveAll(Mockito.argThat(saved -> {
            var iterator = saved.iterator();
            if (!iterator.hasNext()) {
                return false;
            }
            InputField savedField = iterator.next();
            return !iterator.hasNext() && savedField.getName().equals("meterNumber")
                    && savedField.isRequired();
        }));
        Mockito.verify(auditRecorder).record(
                "admin:admin-id", "BILLER_SERVICE_CREATED", "Created ELECTRICITY service",
                "BILLER_CATALOG", created.getId().toString());
    }

    @Test
    void createServiceRejectsInvalidLimitsBeforeSaving() {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");
        Mockito.when(billers.findById(biller.getId())).thenReturn(Optional.of(biller));

        org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
                .isThrownBy(() -> catalog.createService(
                        biller.getId(), "ELECTRICITY", new BigDecimal("10.00"),
                        new BigDecimal("5.00"),
                        List.of(new BillerCatalogService.InputFieldSpec("meter", "TEXT", true, null)),
                        "admin-id"));

        Mockito.verify(services, Mockito.never()).save(Mockito.any(BillerService.class));
    }
}
