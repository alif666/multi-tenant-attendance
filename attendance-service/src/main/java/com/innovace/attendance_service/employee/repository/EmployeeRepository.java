package com.innovace.attendance_service.employee.repository;

import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<EmployeeEntity, Long> {
    Optional<EmployeeEntity> findByTenantIdAndId(long tenantId, long id);
    List<EmployeeEntity> findAllByTenantIdOrderById(long tenantId);
    List<EmployeeEntity> findAllByTenantIdAndOfficeIdInOrderById(long tenantId, List<Long> officeIds);
    boolean existsByTenantIdAndId(long tenantId, long id);
    boolean existsByTenantIdAndEmployeeNumber(long tenantId, String employeeNumber);
    boolean existsByTenantIdAndEmail(long tenantId, String email);
}
