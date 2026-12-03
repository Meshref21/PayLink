package com.paylink;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.paylink.shared.money.Money;

import org.testcontainers.junit.jupiter.Container;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import java.math.BigDecimal;


@SpringBootTest
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
@Testcontainers
class ConfigServiceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    ConfigService configService;

    @Test
    void readsSeededDailyLimit() {
        assertEquals("5000.00", configService.get("limit.daily.basic"));
    }

    @Test
    void missingKeyFailsWithClearError() {
        assertThrows(IllegalStateException.class,
                () -> configService.get("does.not.exist"));
    }

    ///////////////////////////////
    //Tests for getInt and getDecimal
    @Test
    void readsIntegerSetting() {
        assertEquals(5, configService.getInt("velocity.max_payments"));
    }

    @Test
    void readsDecimalSetting() {
        assertEquals(new BigDecimal("0.015"), configService.getDecimal("fee.percentage.rate"));
    }

    @Test
    void nonNumericValueFailsWithClearError() {
        assertThrows(IllegalStateException.class,
                () -> configService.getInt("promotion.biller_code"));
    }
    ///////////////////////////////

    @Test
    void readsMoneySetting() {
        assertEquals(Money.egp("5000.00"), configService.getMoney("limit.daily.basic"));
    }

    @Test
    void nonNumericMoneySettingFailsWithClearError() {
        assertThrows(IllegalStateException.class,
                () -> configService.getMoney("promotion.biller_code"));
    }
}