package com.paylink.catalog;

import com.paylink.fees.FeeRule;
import com.paylink.fees.FeeRuleRepository;
import com.paylink.fees.FeeRuleType;
import com.paylink.fees.FeeService;
import com.paylink.shared.money.Money;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real Flyway chain V1..V5 on a clean PostgreSQL, then checks the seed data,
 * the three catalog repositories, FeeRuleRepository/FeeRule and FeeService end-to-end.
 * If your project already has a shared Testcontainers configuration, replace the
 * @Testcontainers/@Container fields below with it.
 */
@SpringBootTest
@Testcontainers
@Transactional   // each test rolls back
class CatalogSeedIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final UUID ELECTRO_SERVICE = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID AQUA_SERVICE    = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID TOPUP_SERVICE   = UUID.fromString("20000000-0000-0000-0000-000000000003");
    private static final UUID NET_SERVICE     = UUID.fromString("20000000-0000-0000-0000-000000000004");

    @Autowired BillerRepository billers;
    @Autowired BillerServiceRepository services;
    @Autowired InputFieldRepository fields;
    @Autowired FeeRuleRepository feeRules;
    @Autowired BillerCatalogService catalog;
    @Autowired FeeService feeService;
    @Autowired Clock clock;
    @Autowired JdbcTemplate jdbc;

    // ---------- V5 seed + BillerRepository ----------

    @Test
    void fourBillersAreSeededAndActive() {
        assertThat(billers.findByActiveTrue())
                .extracting(Biller::getCode)
                .containsExactlyInAnyOrder("ELECTROCO", "AQUACO", "TOPUP_NET", "NETCO");
    }

    @Test
    void findByCodeFindsSeededBillerWithFixedId() {
        Biller electro = billers.findByCode("ELECTROCO").orElseThrow();

        assertThat(electro.getId()).isEqualTo(UUID.fromString("10000000-0000-0000-0000-000000000001"));
        assertThat(electro.getName()).isEqualTo("ElectroCo");
        assertThat(billers.findByCode("DOES_NOT_EXIST")).isEmpty();
    }

    @Test
    void disabledBillerDisappearsFromCatalog() {
        Biller aqua = billers.findByCode("AQUACO").orElseThrow();
        aqua.setActive(false);
        billers.flush();

        assertThat(catalog.listActiveBillers()).extracting(Biller::getCode).doesNotContain("AQUACO");
        assertThat(catalog.findActiveByCode("AQUACO")).isEmpty();
    }

    // ---------- BillerServiceRepository ----------

    @Test
    void everySeededBillerHasOneActiveServiceWithBriefLimits() {
        for (Biller biller : billers.findAll()) {
            var list = services.findByBillerIdAndActiveTrue(biller.getId());
            assertThat(list).hasSize(1);
            assertThat(list.get(0).minMoney()).isEqualTo(Money.egp("5.00"));
            assertThat(list.get(0).maxMoney()).isEqualTo(Money.egp("10000.00"));
        }
    }

    @Test
    void disabledServiceIsNotReturned() {
        UUID electroId = billers.findByCode("ELECTROCO").orElseThrow().getId();
        BillerService svc = services.findById(ELECTRO_SERVICE).orElseThrow();
        svc.setActive(false);
        services.flush();

        assertThat(services.findByBillerIdAndActiveTrue(electroId)).isEmpty();
    }

    // ---------- InputFieldRepository ----------

    @Test
    void seededInputFieldsMatchEachBillersRequiredInput() {
        assertThat(fields.findByServiceId(ELECTRO_SERVICE)).extracting(InputField::getName).containsExactly("meterNumber");
        assertThat(fields.findByServiceId(AQUA_SERVICE)).extracting(InputField::getName).containsExactly("accountNumber");
        assertThat(fields.findByServiceId(TOPUP_SERVICE))
                .extracting(InputField::getName)
                .containsExactly("phone_number");
        assertThat(fields.findByServiceId(TOPUP_SERVICE))
                .extracting(InputField::getValidationPattern)
                .containsExactly("^01[0125][0-9]{8}$");
        assertThat(fields.findByServiceId(NET_SERVICE)).extracting(InputField::getName).containsExactly("subscriberId");
        assertThat(fields.findByServiceId(ELECTRO_SERVICE)).allMatch(InputField::isRequired);
    }

    // ---------- FeeRule + FeeRuleRepository ----------

    @Test
    void seededFeeRulesPickTheRightStrategyPerService() {
        assertThat(feeRules.findByServiceId(ELECTRO_SERVICE)).map(FeeRule::getRuleType).contains(FeeRuleType.FIXED);
        assertThat(feeRules.findByServiceId(AQUA_SERVICE)).map(FeeRule::getRuleType).contains(FeeRuleType.FIXED);
        assertThat(feeRules.findByServiceId(TOPUP_SERVICE)).map(FeeRule::getRuleType).contains(FeeRuleType.PERCENTAGE);
        assertThat(feeRules.findByServiceId(NET_SERVICE)).map(FeeRule::getRuleType).contains(FeeRuleType.TIERED);
        assertThat(feeRules.findByServiceId(UUID.randomUUID())).isEmpty();
    }

    // ---------- FeeService end-to-end with real config table (V2) ----------

    @Test
    void feeServiceReproducesTheBriefExamples() {
        // electricity: 350.00 + 2.50 = 352.50
        assertThat(feeService.feeFor(ELECTRO_SERVICE, Money.egp("350.00"))).isEqualTo(Money.egp("2.50"));
        assertThat(feeService.totalFor(ELECTRO_SERVICE, Money.egp("350.00"))).isEqualTo(Money.egp("352.50"));
        // water: fixed too
        assertThat(feeService.feeFor(AQUA_SERVICE, Money.egp("80.00"))).isEqualTo(Money.egp("2.50"));
        // mobile top-up: 1.5%, minimum 1
        assertThat(feeService.feeFor(TOPUP_SERVICE, Money.egp("100.00"))).isEqualTo(Money.egp("1.50"));
        assertThat(feeService.feeFor(TOPUP_SERVICE, Money.egp("20.00"))).isEqualTo(Money.egp("1.00"));
        // internet: tiered at 200
        assertThat(feeService.feeFor(NET_SERVICE, Money.egp("200.00"))).isEqualTo(Money.egp("2.00"));
        assertThat(feeService.feeFor(NET_SERVICE, Money.egp("200.01"))).isEqualTo(Money.egp("4.00"));
    }

    @Test
    void activePromotionWindowZeroesFeeForConfiguredBillerOnly() {
        LocalDateTime now = LocalDateTime.now(clock);
        setConfig("promotion.enabled", "true");
        setConfig("promotion.biller_code", "ELECTROCO");
        setConfig("promotion.start", now.minusHours(1).toString());
        setConfig("promotion.end", now.plusHours(1).toString());

        assertThat(feeService.feeFor(ELECTRO_SERVICE, Money.egp("350.00"))).isEqualTo(Money.zeroEgp());
        assertThat(feeService.totalFor(ELECTRO_SERVICE, Money.egp("350.00"))).isEqualTo(Money.egp("350.00"));
        assertThat(feeService.feeFor(AQUA_SERVICE, Money.egp("80.00"))).isEqualTo(Money.egp("2.50"));
    }

    private void setConfig(String key, String value) {
        jdbc.update("UPDATE configuration_settings SET setting_value = ? WHERE setting_key = ?", value, key);
    }
}
