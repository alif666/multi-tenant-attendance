package com.innovace.attendance_service.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "audit_outbox")
public class AuditOutboxEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false) private Long tenantId;
    @Column(name = "entity_type", nullable = false, length = 80) private String entityType;
    @Column(name = "record_id", nullable = false, length = 128) private String recordId;
    @Column(nullable = false, length = 16) private String action;
    @Column(name = "changed_fields", nullable = false, columnDefinition = "json") private String changedFields;
    @Column(name = "actor_type", nullable = false, length = 16) private String actorType;
    @Column(name = "actor_id", nullable = false, length = 128) private String actorId;
    @Column(name = "actor_role", nullable = false, length = 32) private String actorRole;
    @Column(name = "occurred_at_utc", nullable = false) private LocalDateTime occurredAtUtc;
    @Column(nullable = false, length = 40) private String channel;
    @Column(name = "correlation_id", nullable = false, length = 36) private String correlationId;
    @Column(nullable = false, length = 16) private String status;
    @Column(name = "attempt_count", nullable = false) private int attemptCount;
    @Column(name = "next_attempt_at_utc", nullable = false) private LocalDateTime nextAttemptAtUtc;
    @Column(name = "last_error", length = 2000) private String lastError;
    @Column(name = "delivered_at_utc") private LocalDateTime deliveredAtUtc;

    protected AuditOutboxEntry() {}

    public AuditOutboxEntry(long tenantId, String entityType, String recordId, String action,
            String changedFields, String actorType, String actorId, String actorRole,
            String channel, String correlationId) {
        this(tenantId, entityType, recordId, action, changedFields, actorType, actorId, actorRole,
                channel, correlationId, LocalDateTime.now(ZoneOffset.UTC));
    }

    public AuditOutboxEntry(long tenantId, String entityType, String recordId, String action,
            String changedFields, String actorType, String actorId, String actorRole,
            String channel, String correlationId, LocalDateTime occurredAtUtc) {
        this.tenantId = tenantId;
        this.entityType = entityType;
        this.recordId = recordId;
        this.action = action;
        this.changedFields = changedFields;
        this.actorType = actorType;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.occurredAtUtc = occurredAtUtc;
        this.channel = channel;
        this.correlationId = correlationId;
        this.status = "PENDING";
        this.attemptCount = 0;
        this.nextAttemptAtUtc = LocalDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() { return id; }
    public long getTenantId() { return tenantId; }
    public String getEntityType() { return entityType; }
    public String getRecordId() { return recordId; }
    public String getAction() { return action; }
    public String getChangedFields() { return changedFields; }
    public String getActorType() { return actorType; }
    public String getActorId() { return actorId; }
    public String getActorRole() { return actorRole; }
    public LocalDateTime getOccurredAtUtc() { return occurredAtUtc; }
    public String getChannel() { return channel; }
    public String getCorrelationId() { return correlationId; }
    public String getStatus() { return status; }
    public int getAttemptCount() { return attemptCount; }
    public LocalDateTime getNextAttemptAtUtc() { return nextAttemptAtUtc; }
    public String getLastError() { return lastError; }
    public LocalDateTime getDeliveredAtUtc() { return deliveredAtUtc; }

    public void markDelivered(LocalDateTime now) {
        status = "DELIVERED";
        deliveredAtUtc = now;
        lastError = null;
    }

    public void markFailedAttempt(String error, LocalDateTime now) {
        attemptCount++;
        lastError = error.length() > 2000 ? error.substring(0, 2000) : error;
        if (attemptCount >= 5) {
            status = "FAILED";
        } else {
            long delaySeconds = 15L * (1L << (attemptCount - 1));
            nextAttemptAtUtc = now.plusSeconds(delaySeconds);
        }
    }

    public void replay(LocalDateTime now) {
        if (!"FAILED".equals(status)) throw new IllegalStateException("Only failed outbox events can be replayed");
        status = "PENDING";
        attemptCount = 0;
        nextAttemptAtUtc = now;
        lastError = null;
        deliveredAtUtc = null;
    }
}
