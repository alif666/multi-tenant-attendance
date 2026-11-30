package com.innovace.attendance_service.audit.service.impl;

import com.innovace.attendance_service.audit.domain.AuditLogEntry;
import com.innovace.attendance_service.audit.domain.AuditOutboxEntry;
import com.innovace.attendance_service.audit.repository.AuditLogRepository;
import com.innovace.attendance_service.audit.service.AuditOutboxDeliveryService;
import com.innovace.attendance_service.audit.service.AuditOutboxDeliveryException;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditOutboxDeliveryServiceImpl implements AuditOutboxDeliveryService {
    private final EntityManager entityManager;
    private final JdbcTemplate jdbc;
    private final AuditLogRepository auditLogRepository;

    public AuditOutboxDeliveryServiceImpl(EntityManager entityManager, JdbcTemplate jdbc, AuditLogRepository auditLogRepository) {
        this.entityManager = entityManager;
        this.jdbc = jdbc;
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    @Transactional
    public boolean deliverNext() {
        var ids = jdbc.query("SELECT id FROM audit_outbox FORCE INDEX (PRIMARY) WHERE status = 'PENDING' " +
                        "AND next_attempt_at_utc <= UTC_TIMESTAMP(6) ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED",
                (rs, rowNum) -> rs.getLong(1));
        if (ids.isEmpty()) return false;
        AuditOutboxEntry outbox = entityManager.find(AuditOutboxEntry.class, ids.getFirst());
        try {
            auditLogRepository.save(new AuditLogEntry(outbox.getTenantId(), outbox.getEntityType(), outbox.getRecordId(),
                    outbox.getAction(), outbox.getChangedFields(), outbox.getActorType(), outbox.getActorId(),
                    outbox.getActorRole(), outbox.getChannel(), outbox.getCorrelationId(), outbox.getOccurredAtUtc()));
        } catch (RuntimeException failure) {
            throw new AuditOutboxDeliveryException(outbox.getId(), failure);
        }
        jdbc.update("UPDATE audit_outbox SET status = 'DELIVERED', delivered_at_utc = UTC_TIMESTAMP(6), " +
                "last_error = NULL WHERE id = ?", outbox.getId());
        return true;
    }

    @Override
    @Transactional
    public void recordFailure(long id, String message) {
        Integer currentAttempts = jdbc.query("SELECT attempt_count FROM audit_outbox WHERE id = ? AND status = 'PENDING' FOR UPDATE",
                rs -> rs.next() ? rs.getInt(1) : null, id);
        if (currentAttempts == null) return;
        int nextAttempts = currentAttempts + 1;
        if (nextAttempts >= 5) {
            jdbc.update("UPDATE audit_outbox SET attempt_count = ?, status = 'FAILED', last_error = ? WHERE id = ?",
                    nextAttempts, truncate(message), id);
        } else {
            int delaySeconds = 15 * (1 << (nextAttempts - 1));
            jdbc.update("UPDATE audit_outbox SET attempt_count = ?, next_attempt_at_utc = " +
                            "TIMESTAMPADD(SECOND, ?, UTC_TIMESTAMP(6)), last_error = ? WHERE id = ?",
                    nextAttempts, delaySeconds, truncate(message), id);
        }
    }

    @Override
    @Transactional
    public void replayFailed(long id) {
        int updated = jdbc.update("UPDATE audit_outbox SET status = 'PENDING', attempt_count = 0, " +
                "next_attempt_at_utc = UTC_TIMESTAMP(6), last_error = NULL, delivered_at_utc = NULL " +
                "WHERE id = ? AND status = 'FAILED'", id);
        if (updated == 0) throw new IllegalArgumentException("Failed outbox event not found");
    }

    private String truncate(String value) { return value.length() > 2000 ? value.substring(0, 2000) : value; }

}
