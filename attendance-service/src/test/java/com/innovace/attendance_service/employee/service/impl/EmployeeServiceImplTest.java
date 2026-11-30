package com.innovace.attendance_service.employee.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ActorRole;
import com.innovace.attendance_service.common.ApiException;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import com.innovace.attendance_service.employee.dto.SelfProfileUpdateRequest;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceImplTest {
    @Mock EmployeeRepository employees;
    @Mock OfficeRepository offices;
    @Mock OfficeAdminRepository officeAdmins;
    @Mock AuditService auditService;
    @InjectMocks EmployeeServiceImpl employeeService;

    @Test
    void rejectsAttemptToEditUnsupportedSelfFields() {
        SelfProfileUpdateRequest request = new SelfProfileUpdateRequest();
        request.setPhone("+8801000000000");
        request.captureUnsupportedField("active", true);
        ApiException exception = assertThrows(ApiException.class,
                () -> employeeService.updateSelf(new ActorContext(1, 6, ActorRole.EMPLOYEE), request));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    @Test
    void employeeLookupAlwaysIncludesTenantId() {
        when(employees.findByTenantIdAndId(1, 700)).thenReturn(Optional.empty());
        ApiException exception = assertThrows(ApiException.class,
                () -> employeeService.get(new ActorContext(1, 1, ActorRole.ADMIN), 700));
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        verify(employees).findByTenantIdAndId(1, 700);
    }

    @Test
    void selfServiceRequiresEmployeeRole() {
        SelfProfileUpdateRequest request = new SelfProfileUpdateRequest();
        request.setPhone("+8801000000000");
        ApiException exception = assertThrows(ApiException.class,
                () -> employeeService.updateSelf(new ActorContext(1, 1, ActorRole.ADMIN), request));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }
}
