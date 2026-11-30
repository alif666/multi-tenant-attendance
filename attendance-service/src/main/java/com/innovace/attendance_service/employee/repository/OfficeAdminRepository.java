package com.innovace.attendance_service.employee.repository;

import com.innovace.attendance_service.employee.domain.OfficeAdminEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OfficeAdminRepository extends JpaRepository<OfficeAdminEntity, OfficeAdminEntity.OfficeAdminId> {
    boolean existsByTenantIdAndEmployeeId(long tenantId, long employeeId);
    boolean existsByTenantIdAndOfficeIdAndEmployeeId(long tenantId, long officeId, long employeeId);

    @Query("select a.officeId from OfficeAdminEntity a where a.tenantId = :tenantId and a.employeeId = :employeeId")
    List<Long> findOfficeIds(@Param("tenantId") long tenantId, @Param("employeeId") long employeeId);
}
