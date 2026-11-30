package com.innovace.attendance_service.attendance.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PunchEvent(UUID eventId, long tenantId, long employeeId, long officeId,
                         LocalDate workDate, PunchType type, Instant occurredAt,
                         BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyMeters) {
}
