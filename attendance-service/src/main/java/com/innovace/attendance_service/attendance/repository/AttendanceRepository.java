package com.innovace.attendance_service.attendance.repository;

import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface AttendanceRepository extends JpaRepository<AttendanceEntity, Long> {
    Optional<AttendanceEntity> findByTenantIdAndId(long tenantId, long id);
    Optional<AttendanceEntity> findByTenantIdAndEmployeeIdAndWorkDate(long tenantId, long employeeId, LocalDate workDate);
    List<AttendanceEntity> findAllByTenantIdAndOfficeIdInAndStatusOrderByWorkDateAscIdAsc(long tenantId, List<Long> officeIds, String status);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT ar.id FROM attendance_records ar " +
            "JOIN office_admins oa ON oa.tenant_id = ar.tenant_id AND oa.office_id = ar.office_id " +
            "WHERE ar.tenant_id = :tenantId AND oa.employee_id = :actorId " +
            "AND ar.office_id IN (:officeIds) AND ar.id IN (:attendanceIds) AND ar.status = 'PENDING' " +
            "ORDER BY ar.id FOR UPDATE", nativeQuery = true)
    List<Long> findEligiblePendingIdsForUpdate(@Param("tenantId") long tenantId,
            @Param("actorId") long actorId, @Param("officeIds") List<Long> officeIds,
            @Param("attendanceIds") List<Long> attendanceIds);

    @Transactional(propagation = Propagation.MANDATORY)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE attendance_records ar " +
            "JOIN office_admins oa ON oa.tenant_id = ar.tenant_id AND oa.office_id = ar.office_id " +
            "SET ar.status = 'APPROVED', ar.approved_by_employee_id = :actorId, " +
            "ar.approved_at_utc = :approvedAt, ar.updated_at_utc = :approvedAt " +
            "WHERE ar.tenant_id = :tenantId AND oa.employee_id = :actorId " +
            "AND ar.office_id IN (:officeIds) AND ar.id IN (:attendanceIds) AND ar.status = 'PENDING'",
            nativeQuery = true)
    int bulkApprovePending(@Param("tenantId") long tenantId, @Param("actorId") long actorId,
            @Param("officeIds") List<Long> officeIds, @Param("attendanceIds") List<Long> attendanceIds,
            @Param("approvedAt") LocalDateTime approvedAtUtc);
}
