package com.innovace.attendance_service.audit.service;

import com.innovace.attendance_service.common.ActorContext;

public interface AuditService {
    AuditOperationContext createOperationContext();

    void recordEmployeePhoneChange(ActorContext actor, long employeeId, String oldPhone,
                                   String newPhone, AuditOperationContext operationContext);
}
