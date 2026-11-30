package com.innovace.attendance_service.audit.service;

import com.innovace.attendance_service.common.ActorContext;
import java.util.List;

public interface AuditService {
    AuditOperationContext createOperationContext();

    void recordEmployeePhoneChange(ActorContext actor, long employeeId, String oldPhone,
                                   String newPhone, AuditOperationContext operationContext);

    void recordAttendanceBulkApproval(ActorContext actor, List<Long> attendanceIds,
                                      AuditOperationContext operationContext);
}
