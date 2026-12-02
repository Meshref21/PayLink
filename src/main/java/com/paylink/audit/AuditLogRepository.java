package com.paylink.audit;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/**
 * Deliberately extends the marker {@link Repository} (not JpaRepository) so that
 * delete/deleteAll are not available: the audit trail is append-only.
 */
public interface AuditLogRepository extends Repository<AuditLog, Long> {

    <S extends AuditLog> S save(S entry);

    Optional<AuditLog> findById(Long id);

    /** Full history of one entity (e.g. PAYMENT / "PL-123"), oldest first. */
    List<AuditLog> findByEntityTypeAndEntityIdOrderByOccurredAtAscIdAsc(String entityType, String entityId);

    /** Everything one actor did, newest first, paged. */
    Page<AuditLog> findByWhoOrderByOccurredAtDescIdDesc(String who, Pageable pageable);
}
