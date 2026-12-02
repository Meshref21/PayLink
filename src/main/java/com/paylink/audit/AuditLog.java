package com.paylink.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.hibernate.annotations.Immutable;

/**
 * One row of the append-only audit trail (who did what, when and why).
 *
 * <p>Append-only by construction: {@link Immutable} makes Hibernate ignore updates, there are
 * no setters, the columns are {@code updatable = false}, and {@link AuditLogRepository}
 * exposes no delete or update methods. Rows are created through
 * {@link AuditRecorder}, which validates input (hence the package-private constructor).
 */
@Entity
@Immutable
@Table(name = "audit_log")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "who", nullable = false, length = 100, updatable = false)
    private String who;

    @Column(name = "why", length = 255, updatable = false)
    private String why;

    @Column(name = "action", nullable = false, length = 50, updatable = false)
    private String action;

    @Column(name = "entity_type", length = 50, updatable = false)
    private String entityType;

    @Column(name = "entity_id", length = 50, updatable = false)
    private String entityId;

    /** UTC wall-clock time, stored in a plain TIMESTAMP column. */
    @Column(name = "occurred_at", nullable = false, updatable = false)
    private LocalDateTime occurredAt;

    /** For JPA only. */
    protected AuditLog() {
    }

    AuditLog(String who, String action, String why, String entityType, String entityId) {
        this.who = who;
        this.action = action;
        this.why = why;
        this.entityType = entityType;
        this.entityId = entityId;
    }

    @PrePersist
    void onCreate() {
        if (occurredAt == null) {
            occurredAt = LocalDateTime.now(ZoneOffset.UTC);
        }
    }

    public Long getId() {
        return id;
    }

    public String getWho() {
        return who;
    }

    public String getWhy() {
        return why;
    }

    public String getAction() {
        return action;
    }

    public String getEntityType() {
        return entityType;
    }

    public String getEntityId() {
        return entityId;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }
}
