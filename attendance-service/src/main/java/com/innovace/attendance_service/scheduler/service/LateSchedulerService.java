package com.innovace.attendance_service.scheduler.service;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ApiException;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import java.net.InetAddress;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LateSchedulerService {
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration LEASE = Duration.ofMinutes(2);
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final OfficeAdminRepository officeAdmins;
    private final Clock clock;
    private final String instance;
    private final AtomicBoolean failNext = new AtomicBoolean();
    @Value("${attendance.scheduler.enabled:true}") private boolean enabled;

    public LateSchedulerService(JdbcTemplate jdbc, TransactionTemplate tx, OfficeAdminRepository officeAdmins, Clock clock) {
        this.jdbc = jdbc; this.tx = tx; this.officeAdmins = officeAdmins; this.clock = clock;
        String host;
        try { host = InetAddress.getLocalHost().getHostName(); } catch (Exception e) { host = "unknown"; }
        this.instance = host + ":" + UUID.randomUUID();
    }

    @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
    public void scheduledTick() {
        if (!enabled) return;
        materializeDueSlots();
    }

    @Scheduled(fixedDelayString = "${attendance.scheduler.worker-delay-ms:5000}")
    public void workerTick() { if (enabled) drain(100); }

    public void materializeDueSlots() {
        LocalDateTime now = LocalDateTime.now(clock).withSecond(0).withNano(0);
        LocalDateTime slot = now.withMinute((now.getMinute() / 15) * 15);
        List<Long> tenants = jdbc.query("SELECT id FROM tenants", (rs, n) -> rs.getLong(1));
        for (long tenant : tenants) {
            LocalDateTime last = jdbc.query("SELECT MAX(scheduled_at_utc) FROM late_scheduler_runs WHERE tenant_id=? AND trigger_type='SCHEDULED'",
                    rs -> rs.next() ? rs.getObject(1, LocalDateTime.class) : null, tenant);
            LocalDateTime next = last == null ? slot : last.plusMinutes(15);
            while (!next.isAfter(slot)) {
                createRun(tenant, "SCHEDULED:" + next, "SCHEDULED", "late-detection-scheduler", next, null);
                next = next.plusMinutes(15);
            }
        }
    }

    public Map<String, Object> trigger(ActorContext actor) {
        requireAdmin(actor);
        List<Long> offices = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        LocalDateTime now = LocalDateTime.now(clock);
        String key = "MANUAL:" + UUID.randomUUID();
        long run = createRun(actor.tenantId(), key, "MANUAL", Long.toString(actor.actorId()), now, offices);
        drain(100);
        return runDetails(actor.tenantId(), run);
    }

    public Map<String, Object> retry(ActorContext actor, long runId) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        assertRunVisible(actor.tenantId(), runId, officeIds);
        int changed = jdbc.update("UPDATE late_scheduler_work SET status='PENDING', attempt_count=0, next_attempt_at_utc=?, last_error=NULL, lease_owner=NULL, lease_until_utc=NULL, completed_at_utc=NULL WHERE run_id=? AND tenant_id=? AND office_id IN (" + marks(officeIds.size()) + ") AND status='FAILED'",
                concat(LocalDateTime.now(clock), runId, actor.tenantId(), officeIds));
        if (changed > 0) jdbc.update("UPDATE late_scheduler_runs SET status='RUNNING', failed_items=0, completed_at_utc=NULL WHERE id=? AND tenant_id=?", runId, actor.tenantId());
        drain(100);
        return runDetails(actor, runId);
    }

    public List<Map<String, Object>> runs(ActorContext actor) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        if (officeIds.isEmpty()) return List.of();
        List<Map<String,Object>> result=jdbc.queryForList("SELECT r.id,r.run_key,r.trigger_type,r.triggered_by,r.scheduled_at_utc,r.started_at_utc,r.completed_at_utc,r.instances FROM late_scheduler_runs r WHERE r.tenant_id=? AND EXISTS (SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.office_id IN (" + marks(officeIds.size()) + ")) ORDER BY r.id DESC LIMIT 100", concat(actor.tenantId(), officeIds));
        for(Map<String,Object> run:result){
            long runId=((Number)run.get("id")).longValue();
            List<Map<String,Object>> counts=jdbc.queryForList("SELECT status,COUNT(*) AS item_count FROM late_scheduler_work WHERE run_id=? AND tenant_id=? AND office_id IN ("+marks(officeIds.size())+") GROUP BY status",concat(runId,actor.tenantId(),officeIds));
            int total=0,completed=0,failed=0,pending=0;
            for(Map<String,Object> count:counts){int n=((Number)count.get("item_count")).intValue();total+=n;switch((String)count.get("status")){case "COMPLETED"->completed=n;case "FAILED"->failed=n;case "PENDING","CLAIMED"->pending+=n;}}
            String status=pending>0?"RUNNING":failed==total&&failed>0?"FAILED":failed>0?"PARTIAL_FAILED":"COMPLETED";
            run.put("status",status);run.put("total_items",total);run.put("completed_items",completed);run.put("failed_items",failed);
        }
        return result;
    }

    public Map<String, Object> metadata(ActorContext actor) {
        requireAdmin(actor);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("schedule", "0 */15 * * * *"); result.put("timezone", "UTC"); result.put("enabled", enabled);
        result.put("nextRunAtUtc", nextSlot(LocalDateTime.now(clock)));
        result.put("maxAttempts", MAX_ATTEMPTS); result.put("retryDelaySeconds", List.of(15,30,60,120));
        result.put("leaseSeconds", LEASE.toSeconds()); result.put("lastRuns", runs(actor));
        return result;
    }

    public Map<String, Object> runDetails(long tenantId, long runId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT r.id,r.run_key,r.trigger_type,r.triggered_by,r.correlation_id,r.scheduled_at_utc,r.started_at_utc,r.completed_at_utc,r.status,r.total_items,r.completed_items,r.failed_items,r.instances FROM late_scheduler_runs r WHERE r.id=? AND r.tenant_id=?", runId, tenantId);
        if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Scheduler run not found");
        Map<String,Object> row=rows.getFirst();
        row.put("items", jdbc.queryForList("SELECT id,office_id,work_date,status,attempt_count,lease_owner,lease_until_utc,last_error,started_at_utc,completed_at_utc FROM late_scheduler_work WHERE run_id=? AND tenant_id=? ORDER BY office_id", runId, tenantId));
        return row;
    }

    public Map<String, Object> runDetails(ActorContext actor, long runId) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        assertRunVisible(actor.tenantId(), runId, officeIds);
        Map<String,Object> result=runDetails(actor.tenantId(),runId);
        @SuppressWarnings("unchecked") List<Map<String,Object>> items=(List<Map<String,Object>>)result.get("items");
        items.removeIf(item -> !officeIds.contains(((Number)item.get("office_id")).longValue()));
        result.put("total_items",items.size());
        result.put("completed_items",items.stream().filter(i->"COMPLETED".equals(i.get("status"))).count());
        result.put("failed_items",items.stream().filter(i->"FAILED".equals(i.get("status"))).count());
        return result;
    }

    private void assertRunVisible(long tenantId, long runId, List<Long> officeIds) {
        if (officeIds.isEmpty() || jdbc.queryForObject("SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=? AND tenant_id=? AND office_id IN ("+marks(officeIds.size())+")", Integer.class, concat(runId, tenantId, officeIds)) == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "Scheduler run not found");
    }

    public void drain(int limit) {
        for (int i=0;i<limit;i++) {
            Long workId = tx.execute(status -> claimOne());
            if (workId == null) return;
            try { tx.executeWithoutResult(status -> process(workId)); }
            catch (RuntimeException e) { tx.executeWithoutResult(status -> fail(workId, e)); }
        }
    }

    public void injectFailure() { failNext.set(true); }

    private Long claimOne() {
        LocalDateTime now=LocalDateTime.now(clock);
        List<Long> exhausted=jdbc.query("SELECT id FROM late_scheduler_work WHERE status='CLAIMED' AND lease_until_utc<? AND attempt_count>=? FOR UPDATE",(rs,n)->rs.getLong(1),now,MAX_ATTEMPTS);
        if(!exhausted.isEmpty()) {
            jdbc.update("UPDATE late_scheduler_work SET status='FAILED',lease_owner=NULL,lease_until_utc=NULL,last_error=COALESCE(last_error,'Claim lease expired after maximum attempts') WHERE id IN ("+marks(exhausted.size())+")",exhausted.toArray());
            for(long id:exhausted) refreshRunForWork(id);
        }
        List<Long> ids=jdbc.query("SELECT id FROM late_scheduler_work WHERE attempt_count < ? AND ((status='PENDING' AND next_attempt_at_utc<=?) OR (status='CLAIMED' AND lease_until_utc<?)) ORDER BY next_attempt_at_utc,id LIMIT 1 FOR UPDATE SKIP LOCKED", (rs,n)->rs.getLong(1), MAX_ATTEMPTS,now,now);
        if(ids.isEmpty()) return null;
        long id=ids.getFirst();
        jdbc.update("UPDATE late_scheduler_work SET status='CLAIMED',attempt_count=attempt_count+1,lease_owner=?,lease_until_utc=?,started_at_utc=COALESCE(started_at_utc,?) WHERE id=?",instance,now.plus(LEASE),now,id);
        jdbc.update("UPDATE late_scheduler_runs SET status='RUNNING',started_at_utc=COALESCE(started_at_utc,?),instances=JSON_ARRAY_APPEND(instances,'$',?) WHERE id=(SELECT run_id FROM late_scheduler_work WHERE id=?) AND JSON_CONTAINS(instances,JSON_QUOTE(?))=0",now,instance,id,instance);
        return id;
    }

    private void process(long id) {
        Map<String,Object> w=jdbc.queryForMap("SELECT w.*,o.timezone,o.late_after_local_time FROM late_scheduler_work w JOIN offices o ON o.tenant_id=w.tenant_id AND o.id=w.office_id WHERE w.id=? AND w.lease_owner=?",id,instance);
        long tenant=((Number)w.get("tenant_id")).longValue(), office=((Number)w.get("office_id")).longValue();
        LocalDate date=((java.sql.Date)w.get("work_date")).toLocalDate();
        int isoDay=date.getDayOfWeek().getValue();
        Integer working=jdbc.query("SELECT 1 FROM office_working_days WHERE tenant_id=? AND office_id=? AND day_of_week=?",rs->rs.next()?1:null,tenant,office,isoDay);
        LocalDateTime now=LocalDateTime.now(clock);
        if (Boolean.TRUE.equals(failNext.compareAndSet(true, false))) throw new IllegalStateException("Injected scheduler failure");
        LocalTime cutoff=((java.sql.Time)w.get("late_after_local_time")).toLocalTime();
        ZoneId zone=ZoneId.of((String)w.get("timezone"));
        if (LateAttendancePolicy.shouldMarkLate(clock.instant(), date, zone, cutoff, working != null)) markOfficeLate(tenant,office,date,now);
        jdbc.update("UPDATE late_scheduler_work SET status='COMPLETED',completed_at_utc=?,lease_owner=NULL,lease_until_utc=NULL,last_error=NULL WHERE id=? AND lease_owner=?",now,id,instance);
        refreshRun(((Number)w.get("run_id")).longValue());
    }

    private void markOfficeLate(long tenant,long office,LocalDate date,LocalDateTime now) {
        List<Map<String,Object>> employees=jdbc.queryForList("SELECT e.id FROM employees e WHERE e.tenant_id=? AND e.office_id=? AND e.active=TRUE",tenant,office);
        for(Map<String,Object> e:employees) {
            long employee=((Number)e.get("id")).longValue();
            List<Map<String,Object>> prior=jdbc.queryForList("SELECT id,status,clock_in_at_utc FROM attendance_records WHERE tenant_id=? AND employee_id=? AND work_date=? FOR UPDATE",tenant,employee,date);
            if(prior.isEmpty()) {
                jdbc.update("INSERT INTO attendance_records(tenant_id,office_id,employee_id,work_date,status,created_at_utc,updated_at_utc) VALUES(?,?,?,?,'LATE',?,?)",tenant,office,employee,date,now,now);
                Long attendanceId=jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id=? AND employee_id=? AND work_date=?",Long.class,tenant,employee,date);
                String correlation=UUID.randomUUID().toString();
                jdbc.update("INSERT INTO audit_outbox(tenant_id,entity_type,record_id,action,changed_fields,actor_type,actor_id,actor_role,occurred_at_utc,channel,correlation_id,status,attempt_count,next_attempt_at_utc) VALUES(?,'ATTENDANCE',?,'CREATE',JSON_OBJECT('status',JSON_OBJECT('old',NULL,'new','LATE')),'SYSTEM','late-detection-scheduler','SYSTEM',?,'SCHEDULER',?,'PENDING',0,?)",tenant,Long.toString(attendanceId),now,correlation,now);
            } else if (prior.getFirst().get("clock_in_at_utc") == null && !"LATE".equals(prior.getFirst().get("status"))) {
                long attendanceId=((Number)prior.getFirst().get("id")).longValue();
                String oldStatus=(String)prior.getFirst().get("status");
                jdbc.update("UPDATE attendance_records SET status='LATE',updated_at_utc=? WHERE tenant_id=? AND id=? AND clock_in_at_utc IS NULL",now,tenant,attendanceId);
                String correlation=UUID.randomUUID().toString();
                jdbc.update("INSERT INTO audit_outbox(tenant_id,entity_type,record_id,action,changed_fields,actor_type,actor_id,actor_role,occurred_at_utc,channel,correlation_id,status,attempt_count,next_attempt_at_utc) VALUES(?,'ATTENDANCE',?,'UPDATE',JSON_OBJECT('status',JSON_OBJECT('old',?,'new','LATE')),'SYSTEM','late-detection-scheduler','SYSTEM',?,'SCHEDULER',?,'PENDING',0,?)",tenant,Long.toString(attendanceId),oldStatus,now,correlation,now);
            }
        }
    }

    private void fail(long id,RuntimeException error) {
        LocalDateTime now=LocalDateTime.now(clock);
        String message=Optional.ofNullable(error.getMessage()).orElse(error.getClass().getSimpleName());
        if(message.length()>2000) message=message.substring(0,2000);
        jdbc.update("UPDATE late_scheduler_work SET status=IF(attempt_count>=?,'FAILED','PENDING'),next_attempt_at_utc=?,lease_owner=NULL,lease_until_utc=NULL,last_error=? WHERE id=? AND lease_owner=?",MAX_ATTEMPTS,now.plusSeconds(15L << Math.max(0, Math.min(3, attemptCount(id)-1))),message,id,instance);
        refreshRunForWork(id);
    }

    private int attemptCount(long id){return jdbc.queryForObject("SELECT attempt_count FROM late_scheduler_work WHERE id=?",Integer.class,id);}
    private void refreshRunForWork(long id){Long run=jdbc.queryForObject("SELECT run_id FROM late_scheduler_work WHERE id=?",Long.class,id);refreshRun(run);}
    private void refreshRun(long run){
        jdbc.update("UPDATE late_scheduler_runs r SET completed_items=(SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='COMPLETED'),failed_items=(SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED'),status=CASE WHEN EXISTS(SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status IN ('PENDING','CLAIMED')) THEN 'RUNNING' WHEN (SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED')>0 AND (SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED')=(SELECT COUNT(*) FROM late_scheduler_work w WHERE w.run_id=r.id) THEN 'FAILED' WHEN EXISTS(SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status='FAILED') THEN 'PARTIAL_FAILED' ELSE 'COMPLETED' END,completed_at_utc=CASE WHEN EXISTS(SELECT 1 FROM late_scheduler_work w WHERE w.run_id=r.id AND w.status IN ('PENDING','CLAIMED')) THEN NULL ELSE UTC_TIMESTAMP(6) END WHERE r.id=?",run);
    }

    private long createRun(long tenant,String key,String trigger,String actor,LocalDateTime at,List<Long> scope) {
        return tx.execute(status -> {
            jdbc.update("INSERT IGNORE INTO late_scheduler_runs(tenant_id,run_key,trigger_type,triggered_by,correlation_id,scheduled_at_utc,status,instances) VALUES(?,?,?,?,?,?,'PENDING',JSON_ARRAY())",tenant,key,trigger,actor,UUID.randomUUID().toString(),at);
            long run=jdbc.queryForObject("SELECT id FROM late_scheduler_runs WHERE tenant_id=? AND run_key=?",Long.class,tenant,key);
            String sql="SELECT o.id,o.timezone FROM offices o WHERE o.tenant_id=?"+(scope==null?"":" AND o.id IN ("+marks(scope.size())+")");
            List<Object> args=new ArrayList<>();args.add(tenant);if(scope!=null)args.addAll(scope);
            List<Map<String,Object>> offices=jdbc.queryForList(sql,args.toArray());
            int added=0;
            for(Map<String,Object> office:offices){long officeId=((Number)office.get("id")).longValue(); ZoneId z=ZoneId.of((String)office.get("timezone"));LocalDate date=LocalDate.now(clock.withZone(z));
                added+=jdbc.update("INSERT IGNORE INTO late_scheduler_work(run_id,tenant_id,office_id,work_date,status,next_attempt_at_utc) VALUES(?,?,?,?,'PENDING',?)",run,tenant,officeId,date,LocalDateTime.now(clock));}
            jdbc.update("UPDATE late_scheduler_runs SET total_items=(SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=?),status=IF((SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=?)=0,'COMPLETED','PENDING'),completed_at_utc=IF((SELECT COUNT(*) FROM late_scheduler_work WHERE run_id=?)=0,UTC_TIMESTAMP(6),NULL) WHERE id=?",run,run,run,run);
            return run;
        });
    }

    private LocalDateTime nextSlot(LocalDateTime now){return now.withSecond(0).withNano(0).withMinute(((now.getMinute()/15)+1)*15 % 60).plusHours(now.getMinute()>=45?1:0);}
    private void requireAdmin(ActorContext actor){if(actor.role()!=com.innovace.attendance_service.common.ActorRole.ADMIN)throw new ApiException(HttpStatus.FORBIDDEN,"Admin role required");}
    private String marks(int n){if(n<1)return "NULL";return String.join(",",Collections.nCopies(n,"?"));}
    private Object[] concat(Object first,Object second,Object third,List<Long> rest){List<Object> all=new ArrayList<>(List.of(first,second,third));all.addAll(rest);return all.toArray();}
    private Object[] concat(long first,List<Long> rest){List<Object> all=new ArrayList<>();all.add(first);all.addAll(rest);return all.toArray();}
    private Object[] concat(long first,long second,List<Long> rest){List<Object> all=new ArrayList<>();all.add(first);all.add(second);all.addAll(rest);return all.toArray();}
}
