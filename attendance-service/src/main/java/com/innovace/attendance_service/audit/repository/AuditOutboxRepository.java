package com.innovace.attendance_service.audit.repository;

import com.innovace.attendance_service.audit.domain.AuditOutboxEntry;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditOutboxRepository extends JpaRepository<AuditOutboxEntry, Long> {}
