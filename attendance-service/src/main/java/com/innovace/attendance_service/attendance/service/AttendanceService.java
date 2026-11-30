package com.innovace.attendance_service.attendance.service;

import com.innovace.attendance_service.attendance.dto.AttendanceResponse;
import com.innovace.attendance_service.attendance.dto.BulkApprovalRequest;
import com.innovace.attendance_service.attendance.dto.DecisionRequest;
import com.innovace.attendance_service.attendance.dto.PunchQueuedResponse;
import com.innovace.attendance_service.attendance.dto.PunchRequest;
import com.innovace.attendance_service.common.ActorContext;
import java.util.List;
import java.util.UUID;

public interface AttendanceService {
    PunchQueuedResponse clockIn(ActorContext actor, PunchRequest request);
    PunchQueuedResponse clockOut(ActorContext actor, PunchRequest request);
    List<AttendanceResponse> pending(ActorContext actor);
    AttendanceResponse decide(ActorContext actor, long attendanceId, DecisionRequest request);
    int bulkApprove(ActorContext actor, BulkApprovalRequest request);
}
