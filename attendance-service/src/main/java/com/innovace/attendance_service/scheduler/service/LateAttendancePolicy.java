package com.innovace.attendance_service.scheduler.service;

import java.time.*;

public final class LateAttendancePolicy {
    private LateAttendancePolicy() {}

    public static boolean shouldMarkLate(Instant nowUtc, LocalDate workDate, ZoneId officeZone,
                                         LocalTime cutoff, boolean workingDay) {
        if (!workingDay) return false;
        ZonedDateTime officeNow = nowUtc.atZone(officeZone);
        if (officeNow.toLocalDate().isAfter(workDate)) return true;
        return officeNow.toLocalDate().equals(workDate) && officeNow.toLocalTime().isAfter(cutoff);
    }
}
