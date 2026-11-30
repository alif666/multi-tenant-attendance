package com.innovace.attendance_service.attendance.repository;

import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceRepository extends JpaRepository<AttendanceEntity, Long> {
    Optional<AttendanceEntity> findByTenantIdAndId(long tenantId, long id);
    Optional<AttendanceEntity> findByTenantIdAndEmployeeIdAndWorkDate(long tenantId, long employeeId, LocalDate workDate);
    List<AttendanceEntity> findAllByTenantIdAndOfficeIdInAndStatusOrderByWorkDateAscIdAsc(long tenantId, List<Long> officeIds, String status);
}
