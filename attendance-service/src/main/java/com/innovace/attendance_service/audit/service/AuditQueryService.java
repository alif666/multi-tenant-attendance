package com.innovace.attendance_service.audit.service;

import com.innovace.attendance_service.audit.dto.AuditHistoryResponse;
import com.innovace.attendance_service.common.ActorContext;
import java.time.LocalDateTime;

public interface AuditQueryService {
    AuditHistoryResponse employeeHistory(ActorContext actor, long employeeId, int page, int size);
    AuditHistoryResponse search(ActorContext actor, String entityType, String recordId, String actorId,
                                LocalDateTime fromUtc, LocalDateTime toUtc, int page, int size);
}
