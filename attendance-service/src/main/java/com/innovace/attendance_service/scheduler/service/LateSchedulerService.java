package com.innovace.attendance_service.scheduler.service;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ApiException;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import com.innovace.attendance_service.scheduler.repository.LateAttendanceRepository;
import com.innovace.attendance_service.scheduler.repository.LateSchedulerRepository;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LateSchedulerService {
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration LEASE = Duration.ofMinutes(2);

    private final LateSchedulerRepository schedulerRepository;
    private final LateAttendanceRepository attendanceRepository;
    private final TransactionTemplate tx;
    private final OfficeAdminRepository officeAdmins;
    private final Clock clock;
    private final String instance;

    @Value("${attendance.scheduler.enabled:true}")
    private boolean enabled;

    public LateSchedulerService(LateSchedulerRepository schedulerRepository,
            LateAttendanceRepository attendanceRepository, TransactionTemplate tx,
            OfficeAdminRepository officeAdmins, Clock clock) {
        this.schedulerRepository = schedulerRepository;
        this.attendanceRepository = attendanceRepository;
        this.tx = tx;
        this.officeAdmins = officeAdmins;
        this.clock = clock;
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "unknown";
        }
        this.instance = host + ":" + UUID.randomUUID();
    }

    @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
    public void scheduledTick() {
        if (enabled) materializeDueSlots();
    }

    @Scheduled(fixedDelayString = "${attendance.scheduler.worker-delay-ms:5000}")
    public void workerTick() {
        if (enabled) drain(100);
    }

    public void materializeDueSlots() {
        LocalDateTime now = LocalDateTime.now(clock).withSecond(0).withNano(0);
        LocalDateTime slot = now.withMinute((now.getMinute() / 15) * 15);
        for (long tenantId : schedulerRepository.findTenantIds()) {
            LocalDateTime last = schedulerRepository.findLastScheduledSlot(tenantId);
            LocalDateTime next = last == null ? slot : last.plusMinutes(15);
            while (!next.isAfter(slot)) {
                createRun(tenantId, "SCHEDULED:" + next, "SCHEDULED", "late-detection-scheduler", next, null, 0, 0);
                next = next.plusMinutes(15);
            }
        }
    }

    public Map<String, Object> trigger(ActorContext actor) {
        requireAdmin(actor);
        List<Long> offices = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        LocalDateTime now = LocalDateTime.now(clock);
        long runId = createRun(actor.tenantId(), "MANUAL:" + UUID.randomUUID(), "MANUAL",
                Long.toString(actor.actorId()), now, offices, 0, 0);
        drain(100);
        return runDetails(actor.tenantId(), runId);
    }

    public Map<String, Object> triggerReview(ActorContext actor, long officeId,
            int forcedFailures, int pauseFirstAttemptSeconds) {
        requireAdmin(actor);
        if (forcedFailures < 0 || forcedFailures > MAX_ATTEMPTS)
            throw new ApiException(HttpStatus.BAD_REQUEST, "forcedFailures must be between 0 and " + MAX_ATTEMPTS);
        if (pauseFirstAttemptSeconds < 0 || pauseFirstAttemptSeconds > 90)
            throw new ApiException(HttpStatus.BAD_REQUEST, "pauseFirstAttemptSeconds must be between 0 and 90");
        List<Long> offices = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        if (!offices.contains(officeId)) throw new ApiException(HttpStatus.NOT_FOUND, "Office not found");
        LocalDateTime now = LocalDateTime.now(clock);
        long runId = createRun(actor.tenantId(), "REVIEW:" + UUID.randomUUID(), "MANUAL",
                Long.toString(actor.actorId()), now, List.of(officeId), forcedFailures, pauseFirstAttemptSeconds);
        // Background workers process this durable run, letting reviewers inspect and stop its owner.
        return runDetails(actor, runId);
    }

    public Map<String, Object> retry(ActorContext actor, long runId) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        assertRunVisible(actor.tenantId(), runId, officeIds);
        schedulerRepository.retryFailed(actor.tenantId(), runId, officeIds, LocalDateTime.now(clock));
        drain(100);
        return runDetails(actor, runId);
    }

    public List<Map<String, Object>> runs(ActorContext actor) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        List<Map<String, Object>> result = schedulerRepository.findVisibleRuns(actor.tenantId(), officeIds);
        for (Map<String, Object> run : result) {
            long runId = ((Number) run.get("id")).longValue();
            List<Map<String, Object>> counts = schedulerRepository.countVisibleWork(actor.tenantId(), runId, officeIds);
            int total = 0, completed = 0, failed = 0, pending = 0;
            for (Map<String, Object> count : counts) {
                int n = ((Number) count.get("item_count")).intValue();
                total += n;
                switch ((String) count.get("status")) {
                    case "COMPLETED" -> completed = n;
                    case "FAILED" -> failed = n;
                    case "PENDING", "CLAIMED" -> pending += n;
                }
            }
            String status = pending > 0 ? "RUNNING" : failed == total && failed > 0
                    ? "FAILED" : failed > 0 ? "PARTIAL_FAILED" : "COMPLETED";
            run.put("status", status);
            run.put("total_items", total);
            run.put("completed_items", completed);
            run.put("failed_items", failed);
        }
        return result;
    }

    public Map<String, Object> metadata(ActorContext actor) {
        requireAdmin(actor);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("schedule", "0 */15 * * * *");
        result.put("timezone", "UTC");
        result.put("enabled", enabled);
        result.put("nextRunAtUtc", nextSlot(LocalDateTime.now(clock)));
        result.put("maxAttempts", MAX_ATTEMPTS);
        result.put("retryDelaySeconds", List.of(15, 30, 60, 120));
        result.put("leaseSeconds", LEASE.toSeconds());
        result.put("lastRuns", runs(actor));
        return result;
    }

    public Map<String, Object> runDetails(long tenantId, long runId) {
        Map<String, Object> run = schedulerRepository.findRun(tenantId, runId);
        if (run == null) throw new ApiException(HttpStatus.NOT_FOUND, "Scheduler run not found");
        return run;
    }

    public Map<String, Object> runDetails(ActorContext actor, long runId) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdmins.findOfficeIds(actor.tenantId(), actor.actorId());
        assertRunVisible(actor.tenantId(), runId, officeIds);
        Map<String, Object> result = runDetails(actor.tenantId(), runId);
        @SuppressWarnings("unchecked") List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");
        items.removeIf(item -> !officeIds.contains(((Number) item.get("office_id")).longValue()));
        result.put("total_items", items.size());
        result.put("completed_items", items.stream().filter(i -> "COMPLETED".equals(i.get("status"))).count());
        result.put("failed_items", items.stream().filter(i -> "FAILED".equals(i.get("status"))).count());
        return result;
    }

    private void assertRunVisible(long tenantId, long runId, List<Long> officeIds) {
        if (!schedulerRepository.hasVisibleWork(tenantId, runId, officeIds))
            throw new ApiException(HttpStatus.NOT_FOUND, "Scheduler run not found");
    }

    public void drain(int limit) {
        for (int i = 0; i < limit; i++) {
            Long workId = tx.execute(status -> claimOne());
            if (workId == null) return;
            int pauseSeconds = schedulerRepository.consumeFirstAttemptPauseSeconds(workId);
            boolean forceFailure = schedulerRepository.consumeForcedFailure(workId);
            try {
                if (pauseSeconds > 0) Thread.sleep(pauseSeconds * 1000L);
                tx.executeWithoutResult(status -> process(workId, forceFailure));
            } catch (RuntimeException e) {
                tx.executeWithoutResult(status -> fail(workId, e));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                tx.executeWithoutResult(status -> fail(workId, new IllegalStateException("Scheduler worker interrupted", e)));
            }
        }
    }

    private Long claimOne() {
        LocalDateTime now = LocalDateTime.now(clock);
        return schedulerRepository.claimOne(instance, now, now.plus(LEASE), MAX_ATTEMPTS);
    }

    private void process(long id, boolean forceFailure) {
        Map<String, Object> work = schedulerRepository.findClaimedWork(id, instance);
        long tenantId = ((Number) work.get("tenant_id")).longValue();
        long officeId = ((Number) work.get("office_id")).longValue();
        LocalDate workDate = ((java.sql.Date) work.get("work_date")).toLocalDate();
        Integer working = schedulerRepository.findWorkingDay(tenantId, officeId, workDate.getDayOfWeek().getValue());
        LocalDateTime now = LocalDateTime.now(clock);
        if (forceFailure) throw new IllegalStateException("Injected reviewer scheduler failure");
        LocalTime cutoff = ((java.sql.Time) work.get("late_after_local_time")).toLocalTime();
        ZoneId zone = ZoneId.of((String) work.get("timezone"));
        if (LateAttendancePolicy.shouldMarkLate(clock.instant(), workDate, zone, cutoff, working != null))
            markOfficeLate(tenantId, officeId, workDate, now);
        schedulerRepository.completeWork(id, instance, now);
        schedulerRepository.refreshRun(((Number) work.get("run_id")).longValue());
    }

    private void markOfficeLate(long tenantId, long officeId, LocalDate workDate, LocalDateTime now) {
        for (long employeeId : attendanceRepository.findActiveEmployeeIds(tenantId, officeId)) {
            List<Map<String, Object>> prior = attendanceRepository.findAttendanceForUpdate(tenantId, employeeId, workDate);
            if (prior.isEmpty()) {
                attendanceRepository.insertLateMark(tenantId, officeId, employeeId, workDate, now);
            } else if (prior.getFirst().get("clock_in_at_utc") == null && !"LATE".equals(prior.getFirst().get("status"))) {
                long attendanceId = ((Number) prior.getFirst().get("id")).longValue();
                attendanceRepository.updateLateMark(tenantId, attendanceId, (String) prior.getFirst().get("status"), now);
            }
        }
    }

    private void fail(long id, RuntimeException error) {
        LocalDateTime now = LocalDateTime.now(clock);
        String message = Optional.ofNullable(error.getMessage()).orElse(error.getClass().getSimpleName());
        if (message.length() > 2000) message = message.substring(0, 2000);
        int attempt = schedulerRepository.findAttemptCount(id);
        LocalDateTime retryAt = now.plusSeconds(15L << Math.max(0, Math.min(3, attempt - 1)));
        schedulerRepository.failWork(id, instance, message, retryAt, MAX_ATTEMPTS);
        schedulerRepository.refreshRun(schedulerRepository.findRunIdForWork(id));
    }

    private long createRun(long tenantId, String key, String trigger, String actor,
            LocalDateTime at, List<Long> officeScope, int forcedFailures, int pauseFirstAttemptSeconds) {
        Map<Long, LocalDate> workDates = new LinkedHashMap<>();
        for (Map<String, Object> office : schedulerRepository.findOffices(tenantId, officeScope)) {
            long officeId = ((Number) office.get("id")).longValue();
            ZoneId zone = ZoneId.of((String) office.get("timezone"));
            workDates.put(officeId, LocalDate.now(clock.withZone(zone)));
        }
        return schedulerRepository.createRun(tenantId, key, trigger, actor, at,
                LocalDateTime.now(clock), officeScope, workDates, forcedFailures, pauseFirstAttemptSeconds);
    }

    private LocalDateTime nextSlot(LocalDateTime now) {
        return now.withSecond(0).withNano(0).withMinute(((now.getMinute() / 15) + 1) * 15 % 60)
                .plusHours(now.getMinute() >= 45 ? 1 : 0);
    }

    private void requireAdmin(ActorContext actor) {
        if (actor.role() != com.innovace.attendance_service.common.ActorRole.ADMIN)
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
    }
}
