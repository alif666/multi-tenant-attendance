package com.innovace.attendance_service.audit.service;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import java.util.List;

public interface AuditService {
    AuditOperationContext createOperationContext();

    void recordEmployeePhoneChange(ActorContext actor, long employeeId, String oldPhone,
                                   String newPhone, AuditOperationContext operationContext);

    void recordEmployeeDeactivation(ActorContext actor, long employeeId, boolean oldActive,
                                    boolean newActive, AuditOperationContext operationContext);

    void recordAttendanceBulkApproval(ActorContext actor, List<Long> attendanceIds,
                                      AuditOperationContext operationContext);

    void recordQueuedClockIn(PunchEvent event, long attendanceId, String action, String oldStatus, String newStatus);
}
