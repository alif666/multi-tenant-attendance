package com.innovace.attendance_service.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record DecisionRequest(@NotBlank @Pattern(regexp = "APPROVED|REJECTED") String decision) {
}
