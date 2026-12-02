package com.paylink.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entry point other modules use to write the audit trail.
 *
 * <pre>{@code
 * auditRecorder.record("customer:42", "WALLET_TOPUP", "card top-up of 200.00 EGP",
 *                      "WALLET", String.valueOf(walletId));
 * }</pre>
 *
 * <p>Transactions: the methods join the caller's transaction (REQUIRED). If the business
 * change rolls back, the audit row rolls back with it, so the trail never describes
 * something that did not happen. If there is no surrounding transaction, the row is
 * saved in its own.
 *
 * <p>{@code who}, {@code action} and {@code why} are mandatory (the auditability NFR needs
 * who, when and why). {@code why} longer than 255 chars is truncated; other fields that
 * exceed their column are rejected.
 */
@Service
public class AuditRecorder {

    static final int WHO_MAX = 100;
    static final int WHY_MAX = 255;
    static final int ACTION_MAX = 50;
    static final int ENTITY_TYPE_MAX = 50;
    static final int ENTITY_ID_MAX = 50;

    private final AuditLogRepository repository;

    public AuditRecorder(AuditLogRepository repository) {
        this.repository = repository;
    }

    /** Records an action that is not tied to one entity (e.g. a login). */
    @Transactional
    public AuditLog record(String who, String action, String why) {
        return record(who, action, why, null, null);
    }

    /**
     * Records an action on an entity.
     *
     * @param who        actor, e.g. {@code "customer:42"}, {@code "admin:7"}, {@code "SYSTEM"}
     * @param action     short code, e.g. {@code "WALLET_TOPUP"}, {@code "PAYMENT_STATE_CHANGE"}
     * @param why        human-readable reason
     * @param entityType optional, e.g. {@code "PAYMENT"}
     * @param entityId   optional, e.g. the payment reference
     * @throws IllegalArgumentException on missing or too-long input
     */
    @Transactional
    public AuditLog record(String who, String action, String why, String entityType, String entityId) {
        AuditLog entry = new AuditLog(
                required(who, "who", WHO_MAX),
                required(action, "action", ACTION_MAX),
                truncate(required(why, "why", Integer.MAX_VALUE), WHY_MAX),
                optional(entityType, "entityType", ENTITY_TYPE_MAX),
                optional(entityId, "entityId", ENTITY_ID_MAX));
        return repository.save(entry);
    }

    private static String required(String value, String field, int max) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be null or blank");
        }
        return checkLength(value.trim(), field, max);
    }

    private static String optional(String value, String field, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return checkLength(value.trim(), field, max);
    }

    private static String checkLength(String value, String field, int max) {
        if (value.length() > max) {
            throw new IllegalArgumentException(field + " exceeds " + max + " characters");
        }
        return value;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
