package com.paylink.audit;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs against real PostgreSQL: Flyway applies your migrations, and ddl-auto=validate
 * checks that the entity matches the audit_log table.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(AuditRecorder.class)
class AuditRecorderTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    AuditRecorder recorder;
    @Autowired
    AuditLogRepository repository;
    @Autowired
    TestEntityManager em;

    @Test
    void writesAnAuditRowAndReadsAllFieldsBack() {
        LocalDateTime before = LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1);

        AuditLog saved = recorder.record(
                "customer:42", "WALLET_TOPUP", "card top-up of 200.00 EGP", "WALLET", "17");
        em.flush();
        em.clear(); // force a real read from the database

        AuditLog loaded = repository.findById(saved.getId()).orElseThrow();
        LocalDateTime after = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(1);

        assertNotNull(loaded.getId());
        assertEquals("customer:42", loaded.getWho());
        assertEquals("WALLET_TOPUP", loaded.getAction());
        assertEquals("card top-up of 200.00 EGP", loaded.getWhy());
        assertEquals("WALLET", loaded.getEntityType());
        assertEquals("17", loaded.getEntityId());
        assertNotNull(loaded.getOccurredAt());
        assertFalse(loaded.getOccurredAt().isBefore(before));
        assertFalse(loaded.getOccurredAt().isAfter(after));
    }

    @Test
    void entityFieldsAreOptional() {
        AuditLog saved = recorder.record("SYSTEM", "NIGHTLY_RECONCILIATION", "scheduled run");
        em.flush();
        em.clear();

        AuditLog loaded = repository.findById(saved.getId()).orElseThrow();
        assertNull(loaded.getEntityType());
        assertNull(loaded.getEntityId());
        assertEquals("SYSTEM", loaded.getWho());
    }

    @Test
    void findsHistoryOfOneEntityOldestFirst() {
        AuditLog first = recorder.record("SYSTEM", "PAYMENT_INITIATED", "created", "PAYMENT", "PL-1");
        recorder.record("SYSTEM", "WALLET_HOLD", "hold placed", "WALLET", "9");
        AuditLog second = recorder.record("SYSTEM", "PAYMENT_COMPLETED", "biller confirmed", "PAYMENT", "PL-1");
        em.flush();
        em.clear();

        List<AuditLog> history =
                repository.findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc("PAYMENT", "PL-1");

        assertEquals(2, history.size());
        assertEquals(first.getId(), history.get(0).getId());
        assertEquals(second.getId(), history.get(1).getId());
    }

    @Test
    void findsActionsByActorNewestFirst() {
        recorder.record("admin:7", "BILLER_DISABLED", "maintenance", "BILLER", "3");
        AuditLog newest = recorder.record("admin:7", "BILLER_ENABLED", "maintenance over", "BILLER", "3");
        recorder.record("admin:8", "FEE_CHANGED", "new tariff", "FEE_RULE", "1");
        em.flush();
        em.clear();

        Page<AuditLog> page = repository.findByWhoOrderByOccurredAtDescIdDesc("admin:7", PageRequest.of(0, 10));

        assertEquals(2, page.getTotalElements());
        assertEquals(newest.getId(), page.getContent().get(0).getId());
    }

    @Test
    void truncatesVeryLongWhy() {
        AuditLog saved = recorder.record("SYSTEM", "NOTE", "x".repeat(400));
        em.flush();
        em.clear();

        assertEquals(255, repository.findById(saved.getId()).orElseThrow().getWhy().length());
    }

    @Test
    void rejectsMissingMandatoryFields() {
        assertThrows(IllegalArgumentException.class, () -> recorder.record(null, "A", "why"));
        assertThrows(IllegalArgumentException.class, () -> recorder.record("  ", "A", "why"));
        assertThrows(IllegalArgumentException.class, () -> recorder.record("who", "", "why"));
        assertThrows(IllegalArgumentException.class, () -> recorder.record("who", "A", " "));
    }

    @Test
    void rejectsValuesLongerThanTheirColumn() {
        assertThrows(IllegalArgumentException.class, () -> recorder.record("w".repeat(101), "A", "why"));
        assertThrows(IllegalArgumentException.class, () -> recorder.record("who", "a".repeat(51), "why"));
        assertThrows(IllegalArgumentException.class,
                () -> recorder.record("who", "A", "why", "T".repeat(51), "1"));
        assertThrows(IllegalArgumentException.class,
                () -> recorder.record("who", "A", "why", "T", "1".repeat(51)));
    }
}
