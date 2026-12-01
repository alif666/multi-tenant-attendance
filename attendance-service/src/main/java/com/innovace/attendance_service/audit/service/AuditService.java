package com.innovace.attendance_service.audit.service;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import java.util.List;
import java.util.Map;

public interface AuditService {
    AuditOperationContext createOperationContext();

    void recordEmployeeDeactivation(ActorContext actor, long employeeId, boolean oldActive,
                                    boolean newActive, AuditOperationContext operationContext);

    void recordEmployeeChange(ActorContext actor, long employeeId, String action,
                              Map<String, Object> changedFields, AuditOperationContext operationContext);

    void recordAttendanceBulkApproval(ActorContext actor, List<Long> attendanceIds,
                                      AuditOperationContext operationContext);

    void recordAttendanceDecision(ActorContext actor, long attendanceId, String oldStatus, String newStatus,
                                  AuditOperationContext operationContext);

    void recordQueuedClockIn(PunchEvent event, long attendanceId, String action, String oldStatus, String newStatus);

    void recordQueuedClockOut(PunchEvent event, long attendanceId);
}
