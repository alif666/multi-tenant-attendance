package com.innovace.attendance_service.attendance.consumer;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import tools.jackson.databind.ObjectMapper;
import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import com.innovace.attendance_service.attendance.event.PunchType;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import com.innovace.attendance_service.employee.domain.OfficeEntity;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PunchPersistenceConsumerTest {
    @Mock AttendanceRepository attendance;
    @Mock EmployeeRepository employees;
    @Mock OfficeRepository offices;
    @Mock AuditService auditService;
    @InjectMocks PunchPersistenceConsumer consumer;

    @Test
    void replayedClockInDoesNotCreateDuplicateRecord() throws Exception {
        long tenant = 1, employeeId = 6, officeId = 101;
        EmployeeEntity employee = new EmployeeEntity(tenant, officeId, "E-6", "Test", "User", "test@example.test", null, true);
        OfficeEntity office = org.mockito.Mockito.mock(OfficeEntity.class);
        when(office.getId()).thenReturn(officeId);
        when(employees.findByTenantIdAndId(tenant, employeeId)).thenReturn(Optional.of(employee));
        when(offices.findByTenantIdAndId(tenant, officeId)).thenReturn(Optional.of(office));
        AttendanceEntity existing = AttendanceEntity.clockedIn(tenant, officeId, employeeId, LocalDate.of(2026, 11, 30),
                LocalDateTime.of(2026, 11, 30, 4, 0), BigDecimal.ONE, BigDecimal.ONE, null);
        when(attendance.findByTenantIdAndEmployeeIdAndWorkDate(tenant, employeeId, LocalDate.of(2026, 11, 30)))
                .thenReturn(Optional.of(existing));
        PunchEvent event = new PunchEvent(UUID.randomUUID(), tenant, employeeId, officeId,
                LocalDate.of(2026, 11, 30), PunchType.CLOCK_IN, Instant.parse("2026-11-30T04:00:00Z"),
                BigDecimal.ONE, BigDecimal.ONE, null);
        consumer = new PunchPersistenceConsumer(new ObjectMapper(), attendance, employees, offices, auditService);

        consumer.consume(new ObjectMapper().writeValueAsString(event));

        verify(attendance, never()).save(existing);
        verifyNoInteractions(auditService);
    }

    @Test
    void clockInPersistsAuditWithEventAsCorrelationAndEmployeeActor() throws Exception {
        long tenant = 1, employeeId = 6, officeId = 101;
        EmployeeEntity employee = new EmployeeEntity(tenant, officeId, "E-6", "Test", "User", "test@example.test", null, true);
        OfficeEntity office = org.mockito.Mockito.mock(OfficeEntity.class);
        when(office.getId()).thenReturn(officeId);
        when(office.getTimezone()).thenReturn("Asia/Dhaka");
        when(office.getLateAfterLocalTime()).thenReturn(LocalTime.of(10, 0));
        when(employees.findByTenantIdAndId(tenant, employeeId)).thenReturn(Optional.of(employee));
        when(offices.findByTenantIdAndId(tenant, officeId)).thenReturn(Optional.of(office));
        LocalDate workDate = LocalDate.of(2026, 11, 30);
        when(attendance.findByTenantIdAndEmployeeIdAndWorkDate(tenant, employeeId, workDate)).thenReturn(Optional.empty());
        PunchEvent event = new PunchEvent(UUID.randomUUID(), tenant, employeeId, officeId, workDate,
                PunchType.CLOCK_IN, Instant.parse("2026-11-30T04:00:00Z"), BigDecimal.ONE, BigDecimal.TEN, null);
        when(attendance.save(any(AttendanceEntity.class))).thenAnswer(invocation -> {
            AttendanceEntity saved = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });
        consumer = new PunchPersistenceConsumer(new ObjectMapper(), attendance, employees, offices, auditService);

        consumer.consume(new ObjectMapper().writeValueAsString(event));

        verify(auditService).recordQueuedClockIn(eq(event), eq(42L), eq("CREATE"), eq(null), eq("PENDING"));
    }

    @Test
    void firstClockInAfterOfficeCutoffIsLate() throws Exception {
        long tenant = 1, employeeId = 6, officeId = 101;
        EmployeeEntity employee = new EmployeeEntity(tenant, officeId, "E-6", "Test", "User", "test@example.test", null, true);
        OfficeEntity office = org.mockito.Mockito.mock(OfficeEntity.class);
        when(office.getId()).thenReturn(officeId);
        when(office.getTimezone()).thenReturn("Asia/Dhaka");
        when(office.getLateAfterLocalTime()).thenReturn(LocalTime.of(10, 0));
        when(employees.findByTenantIdAndId(tenant, employeeId)).thenReturn(Optional.of(employee));
        when(offices.findByTenantIdAndId(tenant, officeId)).thenReturn(Optional.of(office));
        LocalDate workDate = LocalDate.of(2026, 11, 30);
        when(attendance.findByTenantIdAndEmployeeIdAndWorkDate(tenant, employeeId, workDate)).thenReturn(Optional.empty());
        PunchEvent event = new PunchEvent(UUID.randomUUID(), tenant, employeeId, officeId, workDate,
                PunchType.CLOCK_IN, Instant.parse("2026-11-30T04:01:00Z"), BigDecimal.ONE, BigDecimal.TEN, null);
        when(attendance.save(any(AttendanceEntity.class))).thenAnswer(invocation -> {
            AttendanceEntity saved = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", 42L);
            return saved;
        });
        consumer = new PunchPersistenceConsumer(new ObjectMapper(), attendance, employees, offices, auditService);

        consumer.consume(new ObjectMapper().writeValueAsString(event));

        org.mockito.ArgumentCaptor<AttendanceEntity> saved = org.mockito.ArgumentCaptor.forClass(AttendanceEntity.class);
        verify(attendance).save(saved.capture());
        org.junit.jupiter.api.Assertions.assertEquals("LATE", saved.getValue().getStatus());
        verify(auditService).recordQueuedClockIn(eq(event), eq(42L), eq("CREATE"), eq(null), eq("LATE"));
    }
}
