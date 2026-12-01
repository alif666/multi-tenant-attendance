package com.innovace.attendance_service.scheduler.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import com.innovace.attendance_service.scheduler.repository.LateAttendanceRepository;
import com.innovace.attendance_service.scheduler.repository.LateSchedulerRepository;
import java.sql.Date;
import java.sql.Time;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class LateSchedulerDstTest {
    private static final LocalDate DST_START = LocalDate.of(2026, 3, 8);

    @Test
    void schedulerUsesNewYorkLocalTenOnSpringForwardDate() {
        assertFalse(processAt("2026-03-08T13:59:59Z")); // 09:59:59 EDT
        assertFalse(processAt("2026-03-08T14:00:00Z")); // 10:00:00 EDT
        assertTrue(processAt("2026-03-08T14:00:01Z"));  // 10:00:01 EDT
    }

    private boolean processAt(String instant) {
        LateSchedulerRepository scheduler = mock(LateSchedulerRepository.class);
        LateAttendanceRepository attendance = mock(LateAttendanceRepository.class);
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        Clock clock = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC);

        when(transactions.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        doAnswer(invocation -> {
            Consumer<TransactionStatus> callback = invocation.getArgument(0);
            callback.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactions).executeWithoutResult(any());
        when(scheduler.claimOne(anyString(), any(LocalDateTime.class), any(LocalDateTime.class), eq(5)))
                .thenReturn(76L);
        when(scheduler.findClaimedWork(eq(76L), anyString())).thenReturn(Map.of(
                "tenant_id", 2L,
                "office_id", 201L,
                "work_date", Date.valueOf(DST_START),
                "timezone", "America/New_York",
                "late_after_local_time", Time.valueOf(LocalTime.of(10, 0)),
                "run_id", 45L));
        // March 8, 2026 is Sunday. Treat it as a configured working day for this office fixture.
        when(scheduler.findWorkingDay(2L, 201L, 7)).thenReturn(1);
        when(attendance.findActiveEmployeeIds(2L, 201L)).thenReturn(List.of(700L));
        when(attendance.findAttendanceForUpdate(2L, 700L, DST_START)).thenReturn(List.of());

        LateSchedulerService service = new LateSchedulerService(scheduler, attendance, transactions,
                mock(OfficeAdminRepository.class), clock);
        service.drain(1);

        boolean marked = Instant.parse(instant).atZone(java.time.ZoneId.of("America/New_York"))
                .toLocalTime().isAfter(LocalTime.of(10, 0));
        verify(scheduler).findWorkingDay(2L, 201L, 7);
        verify(attendance, times(marked ? 1 : 0)).findActiveEmployeeIds(2L, 201L);
        verify(scheduler).completeWork(eq(76L), anyString(), any(LocalDateTime.class));
        return marked;
    }
}
