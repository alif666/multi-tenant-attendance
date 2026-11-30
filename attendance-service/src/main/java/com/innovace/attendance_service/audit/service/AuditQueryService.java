package com.innovace.attendance_service.audit.service;

import com.innovace.attendance_service.audit.dto.AuditHistoryResponse;
import com.innovace.attendance_service.common.ActorContext;

public interface AuditQueryService {
    AuditHistoryResponse employeeHistory(ActorContext actor, long employeeId, int page, int size);
}
