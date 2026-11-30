package com.innovace.attendance_service.attendance.dto;

import java.time.LocalDate;
import java.util.UUID;

public record PunchQueuedResponse(UUID eventId, String punch, LocalDate officeWorkDate, String status) {
}
