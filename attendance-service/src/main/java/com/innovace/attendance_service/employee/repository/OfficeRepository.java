package com.innovace.attendance_service.employee.repository;

import com.innovace.attendance_service.employee.domain.OfficeEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OfficeRepository extends JpaRepository<OfficeEntity, Long> {
    Optional<OfficeEntity> findByTenantIdAndId(long tenantId, long id);
}
