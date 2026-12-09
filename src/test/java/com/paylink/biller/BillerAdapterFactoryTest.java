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
}
