package com.paylink.mockbillers.electroco;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ElectroCoRequestSignerTest {

    @Test
    void matchesTheAppSideSignerForPostRequests() {
        String body =
                "{\"meterId\":\"EL-1001\",\"paymentReference\":\"REF-1\""
                        + ",\"amountPiasters\":25050}";
        String signature = ElectroCoRequestSigner.sign(
                "POST", "/api/electroco/v2/payments", 1700000000L, body, "test-secret");
        assertThat(signature).isEqualTo(
                "0cbaa167c3594750ea178fdd1b53746ed50840b57b139e67be2af64d027ec75b");
    }

    @Test
    void matchesTheAppSideSignerForGetRequests() {
        String signature = ElectroCoRequestSigner.sign(
                "GET", "/api/electroco/v2/bills/EL-1001", 1700000000L, "", "test-secret");
        assertThat(signature).isEqualTo(
                "04b8d2c131755e4306b7fd161547ae784aa511857e441a3b9a5b37893fcea652");
    }
}
