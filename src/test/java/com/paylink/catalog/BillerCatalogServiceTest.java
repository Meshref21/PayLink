package com.paylink.catalog;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BillerCatalogServiceTest {

    private final BillerRepository billers = Mockito.mock(BillerRepository.class);
    private final BillerServiceRepository services = Mockito.mock(BillerServiceRepository.class);
    private final InputFieldRepository fields = Mockito.mock(InputFieldRepository.class);
    private final BillerCatalogService catalog = new BillerCatalogService(billers, services, fields);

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
}
