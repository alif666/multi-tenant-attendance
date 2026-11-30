package com.innovace.attendance_service.common;

import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class IdentityService {
    private final EmployeeRepository employees;
    private final OfficeAdminRepository officeAdmins;

    public IdentityService(EmployeeRepository employees, OfficeAdminRepository officeAdmins) {
        this.employees = employees;
        this.officeAdmins = officeAdmins;
    }

    public ActorContext resolve(Long tenantId, Long actorId, String roleHeader) {
        if (tenantId == null || actorId == null || roleHeader == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "X-Tenant-Id, X-Actor-Id, and X-Actor-Role headers are required");
        }
        ActorRole role;
        try {
            role = ActorRole.valueOf(roleHeader.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "X-Actor-Role must be EMPLOYEE or ADMIN");
        }
        if (!employees.existsByTenantIdAndId(tenantId, actorId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Actor does not belong to the selected tenant");
        }
        boolean isAdmin = officeAdmins.existsByTenantIdAndEmployeeId(tenantId, actorId);
        if (role == ActorRole.ADMIN && !isAdmin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Actor role does not match the seeded tenant assignment");
        }
        return new ActorContext(tenantId, actorId, role);
    }
}
