package com.innovace.attendance_service.attendance.consumer;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import tools.jackson.databind.ObjectMapper;
import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import com.innovace.attendance_service.attendance.event.PunchType;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import com.innovace.attendance_service.employee.domain.OfficeEntity;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
        consumer = new PunchPersistenceConsumer(new ObjectMapper(), attendance, employees, offices);

        consumer.consume(new ObjectMapper().writeValueAsString(event));

        verify(attendance, never()).save(existing);
    }
}
