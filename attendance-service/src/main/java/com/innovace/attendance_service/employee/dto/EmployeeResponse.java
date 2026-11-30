package com.innovace.attendance_service.employee.dto;

import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import java.time.Instant;
import java.time.ZoneOffset;

public record EmployeeResponse(long id, long tenantId, long officeId, String employeeNumber,
                               String firstName, String lastName, String email, String phone,
                               boolean active, Instant createdAt, Instant updatedAt) {
    public static EmployeeResponse from(EmployeeEntity employee) {
        return new EmployeeResponse(employee.getId(), employee.getTenantId(), employee.getOfficeId(),
                employee.getEmployeeNumber(), employee.getFirstName(), employee.getLastName(),
                employee.getEmail(), employee.getPhone(), employee.isActive(),
                employee.getCreatedAtUtc().toInstant(ZoneOffset.UTC),
                employee.getUpdatedAtUtc().toInstant(ZoneOffset.UTC));
    }
}
