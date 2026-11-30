package com.innovace.attendance_service.scheduler.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.*;
import org.junit.jupiter.api.Test;

class LateAttendancePolicyTest {
    private static final LocalDate WORK_DATE = LocalDate.of(2026, 3, 8);
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final LocalTime CUTOFF = LocalTime.of(10, 0);

    @Test
    void cutoffIsStrictAndOnlyAppliesOnWorkingDays() {
        assertFalse(late("2026-03-08T13:59:59Z", true));
        assertFalse(late("2026-03-08T14:00:00Z", true));
        assertTrue(late("2026-03-08T14:00:01Z", true));
        assertFalse(late("2026-03-08T14:01:00Z", false));
    }

    @Test
    void officeLocalCutoffUsesDstOffsetAndCatchesUpAfterWorkDate() {
        assertTrue(late("2026-03-08T14:01:00Z", true)); // 10:01 after spring-forward
        assertFalse(LateAttendancePolicy.shouldMarkLate(Instant.parse("2026-03-08T13:30:00Z"),
                WORK_DATE, NEW_YORK, CUTOFF, true)); // 09:30 EDT
        assertTrue(LateAttendancePolicy.shouldMarkLate(Instant.parse("2026-03-09T12:00:00Z"),
                WORK_DATE, NEW_YORK, CUTOFF, true));
    }

    private boolean late(String instant, boolean workingDay) {
        return LateAttendancePolicy.shouldMarkLate(Instant.parse(instant), WORK_DATE, NEW_YORK, CUTOFF, workingDay);
    }
}
