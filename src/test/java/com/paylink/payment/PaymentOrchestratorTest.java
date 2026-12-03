package com.paylink.payment;

import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.shared.money.Money;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentOrchestratorTest {

    private final BillerCatalogService catalog = mock(BillerCatalogService.class);
    private final BillerAdapterFactory factory = mock(BillerAdapterFactory.class);
    private final PaymentOrchestrator orchestrator = new PaymentOrchestrator(catalog, factory);

    @Test
    void inquiryResolvesBillerAdapterAndReturnsItsResponse() {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");
        BillerAdapter adapter = mock(BillerAdapter.class);
        BillerRequest request = request();
        BillerResponse response = new BillerResponse("ref-1", null, "OK", "Due", false);
        when(catalog.findActiveByCode("ELECTROCO")).thenReturn(Optional.of(biller));
        when(factory.getAdapter(biller)).thenReturn(adapter);
        when(adapter.inquire(request)).thenReturn(response);

        assertThat(orchestrator.inquire(request)).isSameAs(response);
        verify(factory).getAdapter(biller);
    }

    @Test
    void paymentUsesTheResolvedBillerAdapter() {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");
        BillerAdapter adapter = mock(BillerAdapter.class);
        BillerRequest request = request();
        BillerResponse response = new BillerResponse("ref-1", "txn-1", "SUCCESS", "Paid", false);
        when(catalog.findActiveByCode("ELECTROCO")).thenReturn(Optional.of(biller));
        when(factory.getAdapter(biller)).thenReturn(adapter);
        when(adapter.pay(request)).thenReturn(response);

        assertThat(orchestrator.pay(request)).isSameAs(response);
        verify(adapter).pay(request);
    }

    @Test
    void rejectsUnknownOrInactiveBillers() {
        when(catalog.findActiveByCode("MISSING")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orchestrator.queryStatus("MISSING", "ref-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("MISSING");
    }

    private static BillerRequest request() {
        return new BillerRequest("ref-1", "ELECTROCO", "ELECTRICITY",
                Money.egp("50.00"), Map.of("meterNumber", "12345678"));
    }
}
