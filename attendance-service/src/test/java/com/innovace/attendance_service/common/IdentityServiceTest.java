package com.innovace.attendance_service.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class IdentityServiceTest {
    @Mock EmployeeRepository employees;
    @Mock OfficeAdminRepository officeAdmins;
    @InjectMocks IdentityService identityService;

    @Test
    void rejectsActorFromAnotherTenant() {
        when(employees.existsByTenantIdAndId(1L, 20L)).thenReturn(false);
        ApiException exception = assertThrows(ApiException.class,
                () -> identityService.resolve(1L, 20L, "EMPLOYEE"));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void adminRoleRequiresSeededOfficeAdminAssignment() {
        when(employees.existsByTenantIdAndId(1L, 20L)).thenReturn(true);
        when(officeAdmins.existsByTenantIdAndEmployeeId(1L, 20L)).thenReturn(false);
        ApiException exception = assertThrows(ApiException.class,
                () -> identityService.resolve(1L, 20L, "ADMIN"));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void acceptsSeededAdminAsEmployeeForOwnPunches() {
        when(employees.existsByTenantIdAndId(1L, 1L)).thenReturn(true);
        when(officeAdmins.existsByTenantIdAndEmployeeId(1L, 1L)).thenReturn(true);
        ActorContext actor = identityService.resolve(1L, 1L, "EMPLOYEE");
        assertEquals(ActorRole.EMPLOYEE, actor.role());
    }
}
