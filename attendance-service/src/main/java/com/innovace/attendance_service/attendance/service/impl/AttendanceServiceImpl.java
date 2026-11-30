package com.innovace.attendance_service.attendance.service.impl;

import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import com.innovace.attendance_service.attendance.dto.AttendanceResponse;
import com.innovace.attendance_service.attendance.dto.BulkApprovalRequest;
import com.innovace.attendance_service.attendance.dto.DecisionRequest;
import com.innovace.attendance_service.attendance.dto.PunchQueuedResponse;
import com.innovace.attendance_service.attendance.dto.PunchRequest;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import com.innovace.attendance_service.attendance.event.PunchType;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.attendance.service.AttendanceService;
import com.innovace.attendance_service.attendance.service.PunchPublisher;
import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ActorRole;
import com.innovace.attendance_service.common.ApiException;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import com.innovace.attendance_service.employee.domain.OfficeEntity;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AttendanceServiceImpl implements AttendanceService {
    private final AttendanceRepository attendance;
    private final EmployeeRepository employees;
    private final OfficeRepository offices;
    private final OfficeAdminRepository officeAdmins;
    private final NamedParameterJdbcTemplate jdbc;
    private final PunchPublisher punchPublisher;
    private final Clock clock;

    public AttendanceServiceImpl(AttendanceRepository attendance, EmployeeRepository employees,
            OfficeRepository offices, OfficeAdminRepository officeAdmins, NamedParameterJdbcTemplate jdbc,
            PunchPublisher punchPublisher, Clock clock) {
        this.attendance = attendance;
        this.employees = employees;
        this.offices = offices;
        this.officeAdmins = officeAdmins;
        this.jdbc = jdbc;
        this.punchPublisher = punchPublisher;
        this.clock = clock;
    }

    @Override
    public PunchQueuedResponse clockIn(ActorContext actor, PunchRequest request) {
        EmployeeEntity employee = requirePunchActor(actor, request.officeId());
        OfficeEntity office = findOffice(actor.tenantId(), request.officeId());
        Instant now = clock.instant();
        LocalDate workDate = now.atZone(ZoneId.of(office.getTimezone())).toLocalDate();
        PunchEvent event = new PunchEvent(UUID.randomUUID(), actor.tenantId(), employee.getId(), office.getId(),
                workDate, PunchType.CLOCK_IN, now, request.latitude(), request.longitude(), request.accuracyMeters());
        punchPublisher.publish(event);
        return new PunchQueuedResponse(event.eventId(), "CLOCK_IN", workDate, "QUEUED");
    }

    @Override
    public PunchQueuedResponse clockOut(ActorContext actor, PunchRequest request) {
        EmployeeEntity employee = requirePunchActor(actor, request.officeId());
        OfficeEntity office = findOffice(actor.tenantId(), request.officeId());
        Instant now = clock.instant();
        LocalDate workDate = now.atZone(ZoneId.of(office.getTimezone())).toLocalDate();
        PunchEvent event = new PunchEvent(UUID.randomUUID(), actor.tenantId(), employee.getId(), office.getId(),
                workDate, PunchType.CLOCK_OUT, now, request.latitude(), request.longitude(), request.accuracyMeters());
        punchPublisher.publish(event);
        return new PunchQueuedResponse(event.eventId(), "CLOCK_OUT", workDate, "QUEUED");
    }

    @Override
    @Transactional(readOnly = true)
    public List<AttendanceResponse> pending(ActorContext actor) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        if (officeIds.isEmpty()) return List.of();
        return attendance.findAllByTenantIdAndOfficeIdInAndStatusOrderByWorkDateAscIdAsc(
                actor.tenantId(), officeIds, "PENDING").stream().map(AttendanceResponse::from).toList();
    }

    @Override
    public AttendanceResponse decide(ActorContext actor, long attendanceId, DecisionRequest request) {
        requireAdmin(actor);
        AttendanceEntity record = attendance.findByTenantIdAndId(actor.tenantId(), attendanceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Attendance entry not found"));
        requireAdminOffice(actor, record.getOfficeId());
        if (!"PENDING".equals(record.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "Only pending entries can be decided");
        }
        record.decide(request.decision(), actor.actorId(), LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        return AttendanceResponse.from(attendance.save(record));
    }

    @Override
    public int bulkApprove(ActorContext actor, BulkApprovalRequest request) {
        requireAdmin(actor);
        List<Long> ids = request.attendanceIds().stream().distinct().toList();
        if (ids.size() != request.attendanceIds().size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Attendance IDs must not contain duplicates");
        }
        List<Long> allowedOfficeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        if (allowedOfficeIds.isEmpty()) return 0;
        String sql = "UPDATE attendance_records ar "
                + "JOIN office_admins oa ON oa.tenant_id = ar.tenant_id AND oa.office_id = ar.office_id "
                + "SET ar.status = 'APPROVED', ar.approved_by_employee_id = :actorId, "
                + "ar.approved_at_utc = :approvedAt, ar.updated_at_utc = :approvedAt "
                + "WHERE ar.tenant_id = :tenantId AND oa.employee_id = :actorId "
                + "AND ar.office_id IN (:officeIds) AND ar.id IN (:ids) AND ar.status = 'PENDING'";
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("actorId", actor.actorId())
                .addValue("approvedAt", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .addValue("tenantId", actor.tenantId())
                .addValue("officeIds", allowedOfficeIds)
                .addValue("ids", ids);
        return jdbc.update(sql, parameters);
    }

    private EmployeeEntity requirePunchActor(ActorContext actor, long officeId) {
        if (actor.role() != ActorRole.EMPLOYEE) throw new ApiException(HttpStatus.FORBIDDEN, "Employee role required to punch attendance");
        EmployeeEntity employee = employees.findByTenantIdAndId(actor.tenantId(), actor.actorId())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "Actor does not belong to the selected tenant"));
        if (!employee.isActive()) throw new ApiException(HttpStatus.FORBIDDEN, "Inactive employees cannot punch attendance");
        if (employee.getOfficeId() != officeId) throw new ApiException(HttpStatus.FORBIDDEN, "Punch office must match the employee's assigned office");
        return employee;
    }

    private OfficeEntity findOffice(long tenantId, long officeId) {
        return offices.findByTenantIdAndId(tenantId, officeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Office not found in tenant"));
    }

    private void requireAdminOffice(ActorContext actor, long officeId) {
        if (!officeAdmins.existsByTenantIdAndOfficeIdAndEmployeeId(actor.tenantId(), officeId, actor.actorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin is not assigned to this office");
        }
    }

    private void requireAdmin(ActorContext actor) {
        if (actor.role() != ActorRole.ADMIN) throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
    }
}
