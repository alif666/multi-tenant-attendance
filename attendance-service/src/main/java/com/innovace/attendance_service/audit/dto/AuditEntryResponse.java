package com.innovace.attendance_service.audit.dto;

import com.innovace.attendance_service.audit.domain.AuditLogEntry;
import java.time.LocalDateTime;

public record AuditEntryResponse(long id, String entityType, String recordId, String action,
        String changedFields, String actorType, String actorId, String actorRole,
        LocalDateTime occurredAtUtc, String channel, String correlationId) {
    public static AuditEntryResponse from(AuditLogEntry entry) {
        return new AuditEntryResponse(entry.getId(), entry.getEntityType(), entry.getRecordId(), entry.getAction(),
                entry.getChangedFields(), entry.getActorType(), entry.getActorId(), entry.getActorRole(),
                entry.getOccurredAtUtc(), entry.getChannel(), entry.getCorrelationId());
    }
}
