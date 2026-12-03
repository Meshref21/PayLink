package com.paylink.catalog;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BillerTest {

    @Test
    void newBillerIsActiveAndHasGeneratedId() {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");

        assertThat(biller.getId()).isNotNull();
        assertThat(biller.getName()).isEqualTo("ElectroCo");
        assertThat(biller.getCode()).isEqualTo("ELECTROCO");
        assertThat(biller.isActive()).isTrue();
    }

    @Test
    void twoBillersGetDifferentIds() {
        assertThat(new Biller("A", "A").getId()).isNotEqualTo(new Biller("B", "B").getId());
    }

    @Test
    void canBeDisabledAndRenamed() {
        Biller biller = new Biller("ElectroCo", "ELECTROCO");

        biller.setActive(false);
        biller.setName("ElectroCo Egypt");

        assertThat(biller.isActive()).isFalse();
        assertThat(biller.getName()).isEqualTo("ElectroCo Egypt");
        assertThat(biller.getCode()).isEqualTo("ELECTROCO");   // code is the stable key
    }
}
