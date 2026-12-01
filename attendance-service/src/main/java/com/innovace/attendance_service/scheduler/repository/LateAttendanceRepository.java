package com.innovace.attendance_service.scheduler.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Persistence operations for scheduler-created attendance marks and their audit events. */
@Repository
public class LateAttendanceRepository {
    private final JdbcTemplate jdbc;

    public LateAttendanceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> findActiveEmployeeIds(long tenantId, long officeId) {
        return jdbc.query("SELECT e.id FROM employees e WHERE e.tenant_id=? AND e.office_id=? AND e.active=TRUE",
                (rs, n) -> rs.getLong(1), tenantId, officeId);
    }

    public List<Map<String, Object>> findAttendanceForUpdate(long tenantId, long employeeId, LocalDate workDate) {
        return jdbc.queryForList("SELECT id,status,clock_in_at_utc FROM attendance_records WHERE tenant_id=? AND employee_id=? AND work_date=? FOR UPDATE",
                tenantId, employeeId, workDate);
    }

    public long insertLateMark(long tenantId, long officeId, long employeeId, LocalDate workDate, LocalDateTime now) {
        jdbc.update("INSERT INTO attendance_records(tenant_id,office_id,employee_id,work_date,status,created_at_utc,updated_at_utc) VALUES(?,?,?,?,'LATE',?,?)",
                tenantId, officeId, employeeId, workDate, now, now);
        long id = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id=? AND employee_id=? AND work_date=?",
                Long.class, tenantId, employeeId, workDate);
        recordAudit(tenantId, id, "CREATE", null, now);
        return id;
    }

    public void updateLateMark(long tenantId, long attendanceId, String oldStatus, LocalDateTime now) {
        jdbc.update("UPDATE attendance_records SET status='LATE',updated_at_utc=? WHERE tenant_id=? AND id=? AND clock_in_at_utc IS NULL",
                now, tenantId, attendanceId);
        recordAudit(tenantId, attendanceId, "UPDATE", oldStatus, now);
    }

    private void recordAudit(long tenantId, long attendanceId, String action, String oldStatus, LocalDateTime now) {
        String changedFields = action.equals("CREATE")
                ? "JSON_OBJECT('status',JSON_OBJECT('old',NULL,'new','LATE'))"
                : "JSON_OBJECT('status',JSON_OBJECT('old',?,'new','LATE'))";
        String sql = "INSERT INTO audit_outbox(tenant_id,entity_type,record_id,action,changed_fields,actor_type,actor_id,actor_role,occurred_at_utc,channel,correlation_id,status,attempt_count,next_attempt_at_utc) VALUES(?,'ATTENDANCE',?, ?," + changedFields + ",'SYSTEM','late-detection-scheduler','SYSTEM',?,'SCHEDULER',?,'PENDING',0,?)";
        String correlationId = UUID.randomUUID().toString();
        if (action.equals("CREATE")) {
            jdbc.update(sql, tenantId, Long.toString(attendanceId), action, now, correlationId, now);
        } else {
            jdbc.update(sql, tenantId, Long.toString(attendanceId), action, oldStatus, now, correlationId, now);
        }
    }
}
