package com.paylink.catalog;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class InputFieldTest {

    @Test
    void keepsConstructorValues() {
        BillerService service = new BillerService(new Biller("ElectroCo", "ELECTROCO"),
                "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("10000.00"));

        InputField field = new InputField(service, "meterNumber", "TEXT", true, "^[0-9]{8,12}$");

        assertThat(field.getName()).isEqualTo("meterNumber");
        assertThat(field.getType()).isEqualTo("TEXT");
        assertThat(field.isRequired()).isTrue();
        assertThat(field.getValidationPattern()).isEqualTo("^[0-9]{8,12}$");
    }

    @Test
    void validationPatternMatchesGoodAndBadMeterNumbers() {
        InputField field = new InputField(null, "meterNumber", "TEXT", true, "^[0-9]{8,12}$");

        assertThat("12345678").matches(field.getValidationPattern());
        assertThat("1234567").doesNotMatch(field.getValidationPattern());
        assertThat("1234abcd").doesNotMatch(field.getValidationPattern());
    }

    @Test
    void patternIsOptional() {
        InputField field = new InputField(null, "note", "TEXT", false, null);

        assertThat(field.isRequired()).isFalse();
        assertThat(field.getValidationPattern()).isNull();
    }
}
