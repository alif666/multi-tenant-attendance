package com.innovace.attendance_service.audit.service;

import java.util.UUID;

/** Identifies one logical audit operation; all rows in a batch can share the same instance. */
public record AuditOperationContext(String correlationId) {
    public AuditOperationContext {
        UUID.fromString(correlationId);
    }
}
