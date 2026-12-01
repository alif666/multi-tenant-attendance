package com.innovace.attendance_service.audit.service.impl;

import com.innovace.attendance_service.audit.repository.AuditOutboxRepository;
import com.innovace.attendance_service.audit.domain.AuditOutboxEntry;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.audit.service.AuditOperationContext;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import com.innovace.attendance_service.common.ActorContext;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class AuditServiceImpl implements AuditService {
    private final AuditOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbc;

    public AuditServiceImpl(AuditOutboxRepository outboxRepository, ObjectMapper objectMapper, JdbcTemplate jdbc) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.jdbc = jdbc;
    }

    @Override
    public AuditOperationContext createOperationContext() {
        return new AuditOperationContext(UUID.randomUUID().toString());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordEmployeeDeactivation(ActorContext actor, long employeeId, boolean oldActive,
                                           boolean newActive, AuditOperationContext operationContext) {
        if (oldActive == newActive) return;
        String changedFields = objectMapper.writeValueAsString(Map.of("active", Map.of(
                "old", oldActive, "new", newActive)));
        outboxRepository.save(new AuditOutboxEntry(actor.tenantId(), "EMPLOYEE", Long.toString(employeeId),
                "UPDATE", changedFields, "USER", Long.toString(actor.actorId()), actor.role().name(),
                "HTTP_API", operationContext.correlationId()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordEmployeeChange(ActorContext actor, long employeeId, String action,
                                     Map<String, Object> changedFields, AuditOperationContext operationContext) {
        if (changedFields.isEmpty()) return;
        outboxRepository.save(new AuditOutboxEntry(actor.tenantId(), "EMPLOYEE", Long.toString(employeeId),
                action, objectMapper.writeValueAsString(changedFields), "USER", Long.toString(actor.actorId()),
                actor.role().name(), "HTTP_API", operationContext.correlationId()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAttendanceBulkApproval(ActorContext actor, List<Long> attendanceIds,
                                             AuditOperationContext operationContext) {
        if (attendanceIds.isEmpty()) return;
        String changedFields = objectMapper.writeValueAsString(Map.of("status", Map.of(
                "old", "PENDING", "new", "APPROVED")));
        LocalDateTime occurredAtUtc = LocalDateTime.now(ZoneOffset.UTC);
        jdbc.batchUpdate("INSERT INTO audit_outbox (tenant_id, entity_type, record_id, action, changed_fields, " +
                        "actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id, status, " +
                        "attempt_count, next_attempt_at_utc) VALUES (?, 'ATTENDANCE', ?, 'UPDATE', ?, 'USER', ?, " +
                        "?, ?, 'HTTP_API', ?, 'PENDING', 0, ?)", attendanceIds, attendanceIds.size(),
                (ps, attendanceId) -> {
                    ps.setLong(1, actor.tenantId());
                    ps.setString(2, Long.toString(attendanceId));
                    ps.setString(3, changedFields);
                    ps.setString(4, Long.toString(actor.actorId()));
                    ps.setString(5, actor.role().name());
                    ps.setObject(6, occurredAtUtc);
                    ps.setString(7, operationContext.correlationId());
                    ps.setObject(8, occurredAtUtc);
                });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAttendanceDecision(ActorContext actor, long attendanceId, String oldStatus, String newStatus,
                                         AuditOperationContext operationContext) {
        String changedFields = objectMapper.writeValueAsString(Map.of("status", Map.of(
                "old", oldStatus, "new", newStatus)));
        outboxRepository.save(new AuditOutboxEntry(actor.tenantId(), "ATTENDANCE", Long.toString(attendanceId),
                "UPDATE", changedFields, "USER", Long.toString(actor.actorId()), actor.role().name(),
                "HTTP_API", operationContext.correlationId()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordQueuedClockIn(PunchEvent event, long attendanceId, String action, String oldStatus, String newStatus) {
        Map<String, Object> changedFields = new LinkedHashMap<>();
        changedFields.put("clockInAtUtc", change(null, LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
        changedFields.put("clockInLatitude", change(null, event.latitude()));
        changedFields.put("clockInLongitude", change(null, event.longitude()));
        changedFields.put("clockInAccuracyMeters", change(null, event.accuracyMeters()));
        if (!Objects.equals(oldStatus, newStatus)) changedFields.put("status", change(oldStatus, newStatus));

        outboxRepository.save(new AuditOutboxEntry(event.tenantId(), "ATTENDANCE", Long.toString(attendanceId),
                action, objectMapper.writeValueAsString(changedFields), "USER", Long.toString(event.employeeId()),
                "EMPLOYEE", "QUEUE_CONSUMER", event.eventId().toString(),
                LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordQueuedClockOut(PunchEvent event, long attendanceId) {
        Map<String, Object> changedFields = new LinkedHashMap<>();
        changedFields.put("clockOutAtUtc", change(null, LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
        changedFields.put("clockOutLatitude", change(null, event.latitude()));
        changedFields.put("clockOutLongitude", change(null, event.longitude()));
        changedFields.put("clockOutAccuracyMeters", change(null, event.accuracyMeters()));
        outboxRepository.save(new AuditOutboxEntry(event.tenantId(), "ATTENDANCE", Long.toString(attendanceId),
                "UPDATE", objectMapper.writeValueAsString(changedFields), "USER", Long.toString(event.employeeId()),
                "EMPLOYEE", "QUEUE_CONSUMER", event.eventId().toString(),
                LocalDateTime.ofInstant(event.occurredAt(), ZoneOffset.UTC)));
    }

    private Map<String, Object> change(Object oldValue, Object newValue) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("old", oldValue);
        values.put("new", newValue);
        return values;
    }
}
