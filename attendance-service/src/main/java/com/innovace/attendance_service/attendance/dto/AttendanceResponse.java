package com.innovace.attendance_service.attendance.dto;

import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.LocalDate;

public record AttendanceResponse(long id, long tenantId, long officeId, long employeeId, LocalDate workDate,
                                 String status, Instant clockInAt, Instant clockOutAt,
                                 BigDecimal clockInLatitude, BigDecimal clockInLongitude,
                                 BigDecimal clockInAccuracyMeters, BigDecimal clockOutLatitude,
                                 BigDecimal clockOutLongitude, BigDecimal clockOutAccuracyMeters,
                                 Long decidedByEmployeeId, Instant decidedAt) {
    public static AttendanceResponse from(AttendanceEntity e) {
        return new AttendanceResponse(e.getId(), e.getTenantId(), e.getOfficeId(), e.getEmployeeId(), e.getWorkDate(),
                e.getStatus(), instant(e.getClockInAtUtc()), instant(e.getClockOutAtUtc()),
                e.getClockInLatitude(), e.getClockInLongitude(), e.getClockInAccuracyMeters(),
                e.getClockOutLatitude(), e.getClockOutLongitude(), e.getClockOutAccuracyMeters(),
                e.getDecidedByEmployeeId(), instant(e.getDecidedAtUtc()));
    }
    private static Instant instant(java.time.LocalDateTime value) { return value == null ? null : value.toInstant(ZoneOffset.UTC); }
}
