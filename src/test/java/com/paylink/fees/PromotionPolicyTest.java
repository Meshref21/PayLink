package com.paylink.fees;

import com.paylink.ConfigService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PromotionPolicyTest {

    private final ConfigService config = Mockito.mock(ConfigService.class);

    @Test
    void activeWhenEnabledBillerMatchesAndInsideWindow() {
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        assertThat(policy.isActiveFor("ELECTROCO")).isTrue();
    }

    @Test
    void activeOnExactStartAndEndBoundaries() {
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");

        assertThat(policyAt("2026-01-01T00:00:00Z").isActiveFor("ELECTROCO")).isTrue();
        assertThat(policyAt("2026-01-31T23:59:59Z").isActiveFor("ELECTROCO")).isTrue();
    }

    @Test
    void matchesBillerCodeCaseInsensitivelyAndTrimmed() {
        stubPromotion("true", "  electroco ", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        assertThat(policy.isActiveFor(" ELECTROCO  ")).isTrue();
    }

    @Test
    void inactiveBeforeStart() {
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2025-12-31T23:59:59Z");

        assertThat(policy.isActiveFor("ELECTROCO")).isFalse();
    }

    @Test
    void inactiveAfterEnd() {
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2026-02-01T00:00:00Z");

        assertThat(policy.isActiveFor("ELECTROCO")).isFalse();
    }

    @Test
    void inactiveWhenDisabled() {
        stubPromotion("false", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        assertThat(policy.isActiveFor("ELECTROCO")).isFalse();
    }

    @Test
    void inactiveForDifferentBillerCode() {
        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        assertThat(policy.isActiveFor("AQUACO")).isFalse();
        assertThat(policy.isActiveFor(null)).isFalse();
    }

    @Test
    void readsConfigurationFreshlyOnEachCheck() {
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        stubPromotion("false", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        assertThat(policy.isActiveFor("ELECTROCO")).isFalse();

        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-01-31T23:59:59");
        assertThat(policy.isActiveFor("ELECTROCO")).isTrue();
    }

    @Test
    void failsClearlyOnMalformedDates() {
        stubPromotion("true", "ELECTROCO", "not-a-date", "2026-01-31T23:59:59");
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        assertThatThrownBy(() -> policy.isActiveFor("ELECTROCO"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("promotion.start");

        stubPromotion("true", "ELECTROCO", "2026-01-01T00:00:00", "2026-13-45");
        assertThatThrownBy(() -> policy.isActiveFor("ELECTROCO"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("promotion.end");
    }

    @Test
    void failsClearlyWhenStartIsAfterEnd() {
        stubPromotion("true", "ELECTROCO", "2026-02-01T00:00:00", "2026-01-01T00:00:00");
        PromotionPolicy policy = policyAt("2026-01-15T12:00:00Z");

        assertThatThrownBy(() -> policy.isActiveFor("ELECTROCO"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("promotion.start");
    }

    private PromotionPolicy policyAt(String utcIsoInstant) {
        return new PromotionPolicy(
                config, Clock.fixed(Instant.parse(utcIsoInstant), ZoneOffset.UTC));
    }

    private void stubPromotion(String enabled, String billerCode, String start, String end) {
        Mockito.when(config.get("promotion.enabled")).thenReturn(enabled);
        Mockito.when(config.get("promotion.biller_code")).thenReturn(billerCode);
        Mockito.when(config.get("promotion.start")).thenReturn(start);
        Mockito.when(config.get("promotion.end")).thenReturn(end);
    }
}
