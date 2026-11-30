package com.innovace.attendance_service.attendance.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.innovace.attendance_service.attendance.dto.BulkApprovalRequest;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.attendance.service.PunchPublisher;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceImplTest {
    @Mock AttendanceRepository attendance;
    @Mock EmployeeRepository employees;
    @Mock OfficeRepository offices;
    @Mock OfficeAdminRepository officeAdmins;
    @Mock NamedParameterJdbcTemplate jdbc;
    @Mock PunchPublisher punchPublisher;

    @Test
    void bulkApprovalIsOneTenantAndOfficeScopedUpdate() {
        AttendanceServiceImpl service = new AttendanceServiceImpl(attendance, employees, offices, officeAdmins,
                jdbc, punchPublisher, Clock.fixed(Instant.parse("2026-11-30T04:00:00Z"), ZoneOffset.UTC));
        ActorContext actor = new ActorContext(2, 3, ActorRole.ADMIN);
        when(officeAdmins.findOfficeIds(2, 3)).thenReturn(List.of(201L));
        when(jdbc.update(any(String.class), any(MapSqlParameterSource.class))).thenReturn(2);

        int updated = service.bulkApprove(actor, new BulkApprovalRequest(List.of(91L, 92L)));

        assertEquals(2, updated);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<MapSqlParameterSource> parameters = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbc).update(sql.capture(), parameters.capture());
        assertTrue(sql.getValue().contains("UPDATE attendance_records"));
        assertTrue(sql.getValue().contains("ar.tenant_id = :tenantId"));
        assertTrue(sql.getValue().contains("ar.office_id IN (:officeIds)"));
        assertEquals(2L, parameters.getValue().getValue("tenantId"));
        assertEquals(List.of(201L), parameters.getValue().getValue("officeIds"));
        assertEquals(List.of(91L, 92L), parameters.getValue().getValue("ids"));
    }
}
