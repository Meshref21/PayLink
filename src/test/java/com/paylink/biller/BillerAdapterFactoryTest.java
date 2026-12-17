package com.paylink.biller;

import com.paylink.catalog.Biller;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class BillerAdapterFactoryTest {

    @Test
    void resolvesAdapterByNormalizedBillerCode() {
        BillerAdapter electroAdapter = mock(BillerAdapter.class);
        BillerAdapter topUpAdapter = mock(BillerAdapter.class);
        BillerAdapterFactory factory = new BillerAdapterFactory(
                Map.of("electroco", electroAdapter, "TOPUP_NET", topUpAdapter));

        assertThat(factory.getAdapter(new Biller("ElectroCo", "ELECTROCO")))
                .isSameAs(electroAdapter);
        assertThat(factory.getAdapter(new Biller("TopUpNet", "topup_net")))
                .isSameAs(topUpAdapter);
    }

    @Test
    void rejectsBillersWithoutConfiguredAdapters() {
        BillerAdapterFactory factory = new BillerAdapterFactory(Map.of());

        assertThatThrownBy(() -> factory.getAdapter(new Biller("NetCo", "NETCO")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NETCO");
    }

    /**
     * Hard case 8 / QA5: adding a brand-new biller means registering one new adapter
     * under its biller code — the factory resolves it with no changes to existing
     * adapters, and the routing reaches the new adapter with the biller's own code.
     */
    @Test
    void addingANewAdapterRequiresOnlyTheIntegrationItself() {
        BillerAdapter electroAdapter = mock(BillerAdapter.class);
        BillerAdapterFactory existing = new BillerAdapterFactory(Map.of("ELECTROCO", electroAdapter));

        // A new biller arrives: one new adapter class registered under its code...
        BillerAdapter testCoAdapter = mock(BillerAdapter.class);
        BillerAdapterFactory upgraded = new BillerAdapterFactory(
                Map.of("ELECTROCO", electroAdapter, "TEST_CO", testCoAdapter));

        // ...and the existing biller keeps routing to the same adapter instance.
        assertThat(upgraded.getAdapter(new Biller("ElectroCo", "ELECTROCO")))
                .isSameAs(electroAdapter);

        // The new biller routes to the new adapter, normalized like any other code.
        Biller newBiller = new Biller("TestCo", "test_co");
        assertThat(upgraded.getAdapter(newBiller)).isSameAs(testCoAdapter);
    }
}
