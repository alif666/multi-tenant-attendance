package com.innovace.attendance_service.attendance.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.innovace.attendance_service.attendance.dto.BulkApprovalRequest;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.attendance.service.PunchPublisher;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.audit.service.AuditOperationContext;
import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ActorRole;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceImplTest {
    @Mock AttendanceRepository attendance;
    @Mock EmployeeRepository employees;
    @Mock OfficeRepository offices;
    @Mock OfficeAdminRepository officeAdmins;
    @Mock PunchPublisher punchPublisher;
    @Mock AuditService auditService;

    @Test
    void bulkApprovalIsOneTenantAndOfficeScopedUpdate() {
        AttendanceServiceImpl service = new AttendanceServiceImpl(attendance, employees, offices, officeAdmins,
                punchPublisher, auditService, Clock.fixed(Instant.parse("2026-11-30T04:00:00Z"), ZoneOffset.UTC));
        ActorContext actor = new ActorContext(2, 3, ActorRole.ADMIN);
        when(officeAdmins.findOfficeIds(2, 3)).thenReturn(List.of(201L));
        when(attendance.findEligiblePendingIdsForUpdate(2, 3, List.of(201L), List.of(91L, 92L)))
                .thenReturn(List.of(91L, 92L));
        when(attendance.bulkApprovePending(2, 3, List.of(201L), List.of(91L, 92L),
                java.time.LocalDateTime.parse("2026-11-30T04:00:00"))).thenReturn(2);
        when(auditService.createOperationContext()).thenReturn(new AuditOperationContext("092fa6ae-5082-4f5d-a209-1c2c269d5fc5"));

        int updated = service.bulkApprove(actor, new BulkApprovalRequest(List.of(91L, 92L)));

        assertEquals(2, updated);
        verify(attendance).bulkApprovePending(2, 3, List.of(201L), List.of(91L, 92L),
                java.time.LocalDateTime.parse("2026-11-30T04:00:00"));
        verify(auditService).recordAttendanceBulkApproval(actor, List.of(91L, 92L),
                new AuditOperationContext("092fa6ae-5082-4f5d-a209-1c2c269d5fc5"));
    }
}
