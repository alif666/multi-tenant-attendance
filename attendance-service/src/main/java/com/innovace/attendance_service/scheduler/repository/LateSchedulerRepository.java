package com.innovace.attendance_service.scheduler.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Persistence boundary for durable scheduler runs and claimed work. */
@Repository
public class LateSchedulerRepository {
    private final JdbcTemplate jdbc;

    public LateSchedulerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> findTenantIds() {
        return jdbc.query("SELECT id FROM tenants", (rs, n) -> rs.getLong(1));
    }

    public List<Map<String, Object>> findOffices(long tenantId, List<Long> officeScope) {
        String query = "SELECT id,timezone FROM offices WHERE tenant_id=?" +
                (officeScope == null ? "" : " AND id IN (" + marks(officeScope.size()) + ")");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (officeScope != null) args.addAll(officeScope);
        return jdbc.queryForList(query, args.toArray());
    }

    public LocalDateTime findLastScheduledSlot(long tenantId) {
        return jdbc.query("SELECT MAX(scheduled_at_utc) FROM late_scheduler_runs WHERE tenant_id=? AND trigger_type='SCHEDULED'",
                rs -> rs.next() ? rs.getObject(1, LocalDateTime.class) : null, tenantId);
    }

    @Transactional
    public long createRun(long tenantId, String key, String trigger, String actor, LocalDateTime at,
            LocalDateTime nextAttemptAt, List<Long> officeScope, Map<Long, LocalDate> officeWorkDates,
            int forcedFailures, int pauseFirstAttemptSeconds) {
        jdbc.update("INSERT IGNORE INTO late_scheduler_runs(tenant_id,run_key,trigger_type,triggered_by,correlation_id,scheduled_at_utc,status,instances,forced_failures_remaining,pause_first_attempt_seconds) VALUES(?,?,?,?,?,?,'PENDING',JSON_ARRAY(),?,?)",
                tenantId, key, trigger, actor, UUID.randomUUID().toString(), at, forcedFailures, pauseFirstAttemptSeconds);
        long runId = jdbc.queryForObject("SELECT id FROM late_scheduler_runs WHERE tenant_id=? AND run_key=?",
                Long.class, tenantId, key);

        String query = "SELECT id FROM offices WHERE tenant_id=?" +
                (officeScope == null ? "" : " AND id IN (" + marks(officeScope.size()) + ")");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (officeScope != null) args.addAll(officeScope);
        List<Long> officeIds = jdbc.query(query, (rs, n) -> rs.getLong(1), args.toArray());
        for (long officeId : officeIds) {
            LocalDate workDate = officeWorkDates.get(officeId);
            jdbc.update("INSERT IGNORE INTO late_scheduler_work(run_id,tenant_id,office_id,work_date,status,next_attempt_at_utc) VALUES(?,?,?,?,'PENDING',?)",
                    runId, tenantId, officeId, workDate, nextAttemptAt);
        }
        jdbc.update("UPDATE late_scheduler_runs SET total_items=(SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=?),status=IF((SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=?)=0,'COMPLETED','PENDING'),completed_at_utc=IF((SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=?)=0,UTC_TIMESTAMP(6),NULL) WHERE id=?",
                runId, runId, runId, runId);
        return runId;
    }

    @Transactional
    public int retryFailed(long tenantId, long runId, List<Long> officeIds, LocalDateTime now) {
        if (officeIds.isEmpty()) return 0;
        int changed = jdbc.update("UPDATE late_scheduler_work SET status='PENDING',attempt_count=0,next_attempt_at_utc=?,last_error=NULL,lease_owner=NULL,lease_until_utc=NULL,completed_at_utc=NULL WHERE run_id=? AND tenant_id=? AND office_id IN (" + marks(officeIds.size()) + ") AND status='FAILED'",
                concat(now, runId, tenantId, officeIds));
        if (changed > 0) jdbc.update("UPDATE late_scheduler_runs SET status='RUNNING',failed_items=0,completed_at_utc=NULL WHERE id=? AND tenant_id=?", runId, tenantId);
        return changed;
    }

    public List<Map<String, Object>> findVisibleRuns(long tenantId, List<Long> officeIds) {
        if (officeIds.isEmpty()) return List.of();
        return jdbc.queryForList("SELECT r.id,r.run_key,r.trigger_type,r.triggered_by,r.scheduled_at_utc,r.started_at_utc,r.completed_at_utc,r.instances FROM late_scheduler_runs r WHERE r.tenant_id=? AND EXISTS (SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.office_id IN (" + marks(officeIds.size()) + ")) ORDER BY r.id DESC LIMIT 100",
                concat(tenantId, officeIds));
    }

    public List<Map<String, Object>> countVisibleWork(long tenantId, long runId, List<Long> officeIds) {
        return jdbc.queryForList("SELECT status,COUNT(*) AS item_count FROM late_scheduler_work WHERE run_id=? AND tenant_id=? AND office_id IN (" + marks(officeIds.size()) + ") GROUP BY status",
                concat(runId, tenantId, officeIds));
    }

    public Map<String, Object> findRun(long tenantId, long runId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT r.id,r.run_key,r.trigger_type,r.triggered_by,r.correlation_id,r.scheduled_at_utc,r.started_at_utc,r.completed_at_utc,r.status,r.total_items,r.completed_items,r.failed_items,r.instances FROM late_scheduler_runs r WHERE r.id=? AND r.tenant_id=?", runId, tenantId);
        if (rows.isEmpty()) return null;
        Map<String, Object> row = rows.getFirst();
        row.put("items", findWorkItems(tenantId, runId));
        return row;
    }

    public List<Map<String, Object>> findWorkItems(long tenantId, long runId) {
        return jdbc.queryForList("SELECT id,office_id,work_date,status,attempt_count,lease_owner,lease_until_utc,last_error,started_at_utc,completed_at_utc FROM late_scheduler_work WHERE run_id=? AND tenant_id=? ORDER BY office_id", runId, tenantId);
    }

    public boolean hasVisibleWork(long tenantId, long runId, List<Long> officeIds) {
        if (officeIds.isEmpty()) return false;
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=? AND tenant_id=? AND office_id IN (" + marks(officeIds.size()) + ")", Integer.class, concat(runId, tenantId, officeIds));
        return count != null && count > 0;
    }

    /** Atomically chooses and leases one unit; SKIP LOCKED lets backend instances compete safely. */
    @Transactional
    public Long claimOne(String instance, LocalDateTime now, LocalDateTime leaseUntil, int maxAttempts) {
        List<Long> exhausted = jdbc.query("SELECT id FROM late_scheduler_work WHERE status='CLAIMED' AND lease_until_utc<? AND attempt_count>=? FOR UPDATE",
                (rs, n) -> rs.getLong(1), now, maxAttempts);
        if (!exhausted.isEmpty()) {
            jdbc.update("UPDATE late_scheduler_work SET status='FAILED',lease_owner=NULL,lease_until_utc=NULL,last_error=COALESCE(last_error,'Claim lease expired after maximum attempts') WHERE id IN (" + marks(exhausted.size()) + ")", exhausted.toArray());
            exhausted.forEach(this::refreshRunForWork);
        }
        List<Long> ids = jdbc.query("SELECT id FROM late_scheduler_work WHERE attempt_count < ? AND ((status='PENDING' AND next_attempt_at_utc<=?) OR (status='CLAIMED' AND lease_until_utc<?)) ORDER BY next_attempt_at_utc,id LIMIT 1 FOR UPDATE SKIP LOCKED",
                (rs, n) -> rs.getLong(1), maxAttempts, now, now);
        if (ids.isEmpty()) return null;
        long id = ids.getFirst();
        jdbc.update("UPDATE late_scheduler_work SET status='CLAIMED',attempt_count=attempt_count+1,lease_owner=?,lease_until_utc=?,started_at_utc=COALESCE(started_at_utc,?) WHERE id=?", instance, leaseUntil, now, id);
        jdbc.update("UPDATE late_scheduler_runs SET status='RUNNING',started_at_utc=COALESCE(started_at_utc,?),instances=JSON_ARRAY_APPEND(instances,'$',?) WHERE id=(SELECT run_id FROM late_scheduler_work WHERE id=?) AND JSON_CONTAINS(instances,JSON_QUOTE(?))=0", now, instance, id, instance);
        return id;
    }

    public Map<String, Object> findClaimedWork(long id, String instance) {
        return jdbc.queryForMap("SELECT w.*,o.timezone,o.late_after_local_time FROM late_scheduler_work w JOIN offices o ON o.tenant_id=w.tenant_id AND o.id=w.office_id WHERE w.id=? AND w.lease_owner=?", id, instance);
    }

    public Integer findWorkingDay(long tenantId, long officeId, int isoDay) {
        return jdbc.query("SELECT 1 FROM office_working_days WHERE tenant_id=? AND office_id=? AND day_of_week=?", rs -> rs.next() ? 1 : null, tenantId, officeId, isoDay);
    }

    public void completeWork(long id, String instance, LocalDateTime now) {
        jdbc.update("UPDATE late_scheduler_work SET status='COMPLETED',completed_at_utc=?,lease_owner=NULL,lease_until_utc=NULL,last_error=NULL WHERE id=? AND lease_owner=?", now, id, instance);
    }

    public void failWork(long id, String instance, String message, LocalDateTime retryAt, int maxAttempts) {
        jdbc.update("UPDATE late_scheduler_work SET status=IF(attempt_count>=?,'FAILED','PENDING'),next_attempt_at_utc=?,lease_owner=NULL,lease_until_utc=NULL,last_error=? WHERE id=? AND lease_owner=?", maxAttempts, retryAt, message, id, instance);
    }

    public int findAttemptCount(long id) {
        return jdbc.queryForObject("SELECT attempt_count FROM late_scheduler_work WHERE id=?", Integer.class, id);
    }

    public Long findRunIdForWork(long id) {
        return jdbc.queryForObject("SELECT run_id FROM late_scheduler_work WHERE id=?", Long.class, id);
    }

    /** Atomically consumes a review-only failure token shared by all backend instances. */
    public boolean consumeForcedFailure(long workId) {
        return jdbc.update("UPDATE late_scheduler_runs SET forced_failures_remaining=forced_failures_remaining-1 WHERE id=(SELECT run_id FROM late_scheduler_work WHERE id=?) AND forced_failures_remaining>0", workId) == 1;
    }

    /** Consumes a one-time delay on the first claimed attempt so a reviewer can stop its owner. */
    @Transactional
    public int consumeFirstAttemptPauseSeconds(long workId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT w.run_id,w.attempt_count,r.pause_first_attempt_seconds FROM late_scheduler_work w JOIN late_scheduler_runs r ON r.id=w.run_id WHERE w.id=? FOR UPDATE", workId);
        if (rows.isEmpty() || ((Number) rows.getFirst().get("attempt_count")).intValue() != 1) return 0;
        long runId = ((Number) rows.getFirst().get("run_id")).longValue();
        int seconds = ((Number) rows.getFirst().get("pause_first_attempt_seconds")).intValue();
        if (seconds > 0) jdbc.update("UPDATE late_scheduler_runs SET pause_first_attempt_seconds=0 WHERE id=?", runId);
        return seconds;
    }

    public void refreshRun(long runId) {
        jdbc.update("UPDATE late_scheduler_runs r SET completed_items=(SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='COMPLETED'),failed_items=(SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED'),status=CASE WHEN EXISTS(SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status IN ('PENDING','CLAIMED')) THEN 'RUNNING' WHEN (SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED')>0 AND (SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED')=(SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id) THEN 'FAILED' WHEN EXISTS(SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED') THEN 'PARTIAL_FAILED' ELSE 'COMPLETED' END,completed_at_utc=CASE WHEN EXISTS(SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status IN ('PENDING','CLAIMED')) THEN NULL ELSE UTC_TIMESTAMP(6) END WHERE r.id=?", runId);
    }

    private void refreshRunForWork(long id) {
        refreshRun(findRunIdForWork(id));
    }

    private static String marks(int count) {
        return count < 1 ? "NULL" : String.join(",", Collections.nCopies(count, "?"));
    }

    private static Object[] concat(Object first, Object second, Object third, List<Long> rest) {
        List<Object> all = new ArrayList<>(List.of(first, second, third));
        all.addAll(rest);
        return all.toArray();
    }

    private static Object[] concat(long first, List<Long> rest) {
        List<Object> all = new ArrayList<>();
        all.add(first);
        all.addAll(rest);
        return all.toArray();
    }

    private static Object[] concat(long first, long second, List<Long> rest) {
        List<Object> all = new ArrayList<>();
        all.add(first);
        all.add(second);
        all.addAll(rest);
        return all.toArray();
    }
}
