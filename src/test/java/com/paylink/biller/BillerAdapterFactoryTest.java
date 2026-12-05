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
        BillerAdapter adapter = mock(BillerAdapter.class);
        BillerAdapterFactory factory = new BillerAdapterFactory(Map.of("electroco", adapter));

        assertThat(factory.getAdapter(new Biller("ElectroCo", "ELECTROCO"))).isSameAs(adapter);
    }

    @Test
    void rejectsBillersWithoutConfiguredAdapters() {
        BillerAdapterFactory factory = new BillerAdapterFactory(Map.of());

        assertThatThrownBy(() -> factory.getAdapter(new Biller("NetCo", "NETCO")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NETCO");
    }
}
