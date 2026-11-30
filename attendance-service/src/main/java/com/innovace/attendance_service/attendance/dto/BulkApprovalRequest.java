package com.innovace.attendance_service.attendance.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BulkApprovalRequest(@NotEmpty @Size(max = 1000) List<Long> attendanceIds) {
}
