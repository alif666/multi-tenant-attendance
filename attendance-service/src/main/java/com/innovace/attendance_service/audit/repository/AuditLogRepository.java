package com.innovace.attendance_service.audit.repository;

import com.innovace.attendance_service.audit.domain.AuditLogEntry;
import org.springframework.data.repository.Repository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AuditLogRepository extends Repository<AuditLogEntry, Long> {
    AuditLogEntry save(AuditLogEntry entry);
    Page<AuditLogEntry> findByTenantIdAndEntityTypeAndRecordIdOrderByOccurredAtUtcDescIdDesc(
            long tenantId, String entityType, String recordId, Pageable pageable);
}
