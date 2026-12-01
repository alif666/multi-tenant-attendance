package com.innovace.attendance_service.attendance.consumer;

import tools.jackson.databind.ObjectMapper;
import com.innovace.attendance_service.attendance.config.KafkaConfiguration;
import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import com.innovace.attendance_service.attendance.event.PunchType;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import com.innovace.attendance_service.employee.domain.OfficeEntity;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZoneId;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PunchPersistenceConsumer {
    private final ObjectMapper objectMapper;
    private final AttendanceRepository attendance;
    private final EmployeeRepository employees;
    private final OfficeRepository offices;
    private final AuditService auditService;

    public PunchPersistenceConsumer(ObjectMapper objectMapper, AttendanceRepository attendance,
                                    EmployeeRepository employees, OfficeRepository offices, AuditService auditService) {
        this.objectMapper = objectMapper;
        this.attendance = attendance;
        this.employees = employees;
        this.offices = offices;
        this.auditService = auditService;
    }

    @KafkaListener(topics = KafkaConfiguration.PUNCH_TOPIC, groupId = "attendance-punch-persistence")
    @Transactional
    public void consume(String payload) throws Exception {
        PunchEvent event = objectMapper.readValue(payload, PunchEvent.class);
        EmployeeEntity employee = employees.findByTenantIdAndId(event.tenantId(), event.employeeId())
                .orElseThrow(() -> new IllegalArgumentException("Punch employee does not exist in tenant"));
        OfficeEntity office = offices.findByTenantIdAndId(event.tenantId(), event.officeId())
                .orElseThrow(() -> new IllegalArgumentException("Punch office does not exist in tenant"));
        if (!employee.getOfficeId().equals(office.getId())) throw new IllegalArgumentException("Punch office does not match employee assignment");
        LocalDateTime atUtc = LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC);
        AttendanceEntity record = attendance.findByTenantIdAndEmployeeIdAndWorkDate(event.tenantId(), event.employeeId(), event.workDate()).orElse(null);
        if (event.type() == PunchType.CLOCK_IN) {
            if (record != null && record.getClockInAtUtc() != null) return;
            boolean created = record == null;
            String oldStatus = created ? null : record.getStatus();
            if (record == null) {
                record = AttendanceEntity.clockedIn(event.tenantId(), event.officeId(), event.employeeId(), event.workDate(),
                        atUtc, event.latitude(), event.longitude(), event.accuracyMeters());
                if (atUtc.atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.of(office.getTimezone()))
                        .toLocalTime().isAfter(office.getLateAfterLocalTime())) record.markLate();
            } else {
                record.clockIn(atUtc, event.latitude(), event.longitude(), event.accuracyMeters());
                record.markPending();
            }
            AttendanceEntity saved = attendance.save(record);
            auditService.recordQueuedClockIn(event, saved.getId(), created ? "CREATE" : "UPDATE", oldStatus, saved.getStatus());
            return;
        }
        if (record == null || record.getClockInAtUtc() == null) throw new IllegalStateException("Clock Out arrived before Clock In persistence");
        if (record.getClockOutAtUtc() != null) return;
        record.clockOut(atUtc, event.latitude(), event.longitude(), event.accuracyMeters());
        AttendanceEntity saved = attendance.save(record);
        auditService.recordQueuedClockOut(event, saved.getId());
    }
}
