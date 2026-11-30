package com.innovace.attendance_service.audit.repository;

import com.innovace.attendance_service.audit.dto.AuditEntryResponse;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AuditSearchRepository {
    private static final String SCOPE = "((l.entity_type = 'EMPLOYEE' AND EXISTS (SELECT 1 FROM employees e " +
            "JOIN office_admins oa ON oa.tenant_id=e.tenant_id AND oa.office_id=e.office_id " +
            "WHERE e.tenant_id=l.tenant_id AND e.id=CAST(l.record_id AS UNSIGNED) " +
            "AND CAST(e.id AS CHAR)=l.record_id AND oa.employee_id=?)) " +
            "OR (l.entity_type = 'ATTENDANCE' AND EXISTS (SELECT 1 FROM attendance_records a " +
            "JOIN office_admins oa ON oa.tenant_id=a.tenant_id AND oa.office_id=a.office_id " +
            "WHERE a.tenant_id=l.tenant_id AND a.id=CAST(l.record_id AS UNSIGNED) " +
            "AND CAST(a.id AS CHAR)=l.record_id AND oa.employee_id=?)))";
    private final JdbcTemplate jdbc;

    public AuditSearchRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public long count(long tenantId, long adminId, String entityType, String recordId, String actorId,
                      LocalDateTime fromUtc, LocalDateTime toUtc) {
        String sql = "SELECT COUNT(*) FROM audit_log_entries l WHERE l.tenant_id=? AND " + SCOPE + filters();
        return jdbc.queryForObject(sql, Long.class, params(tenantId, adminId, entityType, recordId, actorId, fromUtc, toUtc));
    }

    public List<AuditEntryResponse> find(long tenantId, long adminId, String entityType, String recordId, String actorId,
                                         LocalDateTime fromUtc, LocalDateTime toUtc, int limit, long offset) {
        String sql = "SELECT l.id,l.entity_type,l.record_id,l.action,l.changed_fields,l.actor_type,l.actor_id,l.actor_role," +
                "l.occurred_at_utc,l.channel,l.correlation_id FROM audit_log_entries l WHERE l.tenant_id=? AND " +
                SCOPE + filters() + " ORDER BY l.occurred_at_utc DESC,l.id DESC LIMIT ? OFFSET ?";
        Object[] base = params(tenantId, adminId, entityType, recordId, actorId, fromUtc, toUtc);
        Object[] all = java.util.Arrays.copyOf(base, base.length + 2);
        all[base.length] = limit; all[base.length + 1] = offset;
        return jdbc.query(sql, (rs, row) -> new AuditEntryResponse(rs.getLong("id"), rs.getString("entity_type"),
                rs.getString("record_id"), rs.getString("action"), rs.getString("changed_fields"),
                rs.getString("actor_type"), rs.getString("actor_id"), rs.getString("actor_role"),
                rs.getObject("occurred_at_utc", LocalDateTime.class), rs.getString("channel"),
                rs.getString("correlation_id")), all);
    }

    private static String filters() {
        return " AND (? IS NULL OR l.entity_type=?) AND (? IS NULL OR l.record_id=?)" +
                " AND (? IS NULL OR l.actor_id=?) AND (? IS NULL OR l.occurred_at_utc>=?)" +
                " AND (? IS NULL OR l.occurred_at_utc<?)";
    }
    private static Object[] params(long tenantId, long adminId, String entityType, String recordId, String actorId,
                                   LocalDateTime fromUtc, LocalDateTime toUtc) {
        return new Object[] {tenantId, adminId, adminId, entityType, entityType, recordId, recordId,
                actorId, actorId, fromUtc, fromUtc, toUtc, toUtc};
    }
}
