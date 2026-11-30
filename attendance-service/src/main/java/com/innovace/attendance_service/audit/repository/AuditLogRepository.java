package com.innovace.attendance_service.audit.repository;

import com.innovace.attendance_service.audit.domain.AuditLogEntry;
import org.springframework.data.repository.Repository;

public interface AuditLogRepository extends Repository<AuditLogEntry, Long> {
    AuditLogEntry save(AuditLogEntry entry);
}
