package com.innovace.attendance_service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.innovace.attendance_service.attendance.domain.AttendanceEntity;
import com.innovace.attendance_service.attendance.consumer.PunchPersistenceConsumer;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import com.innovace.attendance_service.attendance.repository.AttendanceRepository;
import com.innovace.attendance_service.audit.service.impl.AuditOutboxWorker;
import com.innovace.attendance_service.audit.service.AuditOutboxDeliveryService;
import com.innovace.attendance_service.audit.domain.AuditOutboxEntry;
import com.innovace.attendance_service.audit.repository.AuditOutboxRepository;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;
import com.innovace.attendance_service.attendance.service.PunchPublisher;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.kafka.listener.auto-startup=false", "attendance.audit-outbox.poll-interval-ms=3600000",
                "attendance.audit-outbox.initial-delay-ms=3600000"})
@ActiveProfiles("integration")
@AutoConfigureTestRestTemplate
class AttendanceApiIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired EmployeeRepository employees;
    @Autowired AttendanceRepository attendance;
    @Autowired JdbcTemplate jdbc;
    @Autowired PunchPersistenceConsumer consumer;
    @Autowired ObjectMapper objectMapper;
    @Autowired AuditOutboxWorker auditOutboxWorker;
    @Autowired AuditOutboxDeliveryService auditOutboxDeliveryService;
    @Autowired AuditOutboxRepository auditOutboxRepository;
    @MockitoBean PunchPublisher punchPublisher;
    private final List<Long> createdEmployeeIds = new ArrayList<>();

    @Test
    void tenantScopedEmployeeAndAttendanceFlowsWorkEndToEnd() throws Exception {
        doAnswer(invocation -> {
            PunchEvent event = invocation.getArgument(0);
            consumer.consume(objectMapper.writeValueAsString(event));
            return null;
        }).when(punchPublisher).publish(any(PunchEvent.class));
        long employeeId = createEmployee("API-" + UUID.randomUUID(), "api-" + UUID.randomUUID() + "@example.test");
        long secondEmployeeId = createEmployee("API-" + UUID.randomUUID(), "api-" + UUID.randomUUID() + "@example.test");
        long thirdEmployeeId = createEmployee("API-" + UUID.randomUUID(), "api-" + UUID.randomUUID() + "@example.test");

        ResponseEntity<Map<String, Object>> crossTenant = request(HttpMethod.GET,
                "/api/v1/employees/" + employeeId, 2, 3, "ADMIN", null);
        assertEquals(HttpStatus.NOT_FOUND, crossTenant.getStatusCode(), "Other tenant must not discover the employee");

        ResponseEntity<Map<String, Object>> selfUpdate = request(HttpMethod.PATCH, "/api/v1/employees/me",
                1, employeeId, "EMPLOYEE", Map.of("phone", "+8801700000001"));
        assertEquals(HttpStatus.OK, selfUpdate.getStatusCode());
        assertEquals("+8801700000001", selfUpdate.getBody().get("phone"));

        ResponseEntity<Map<String, Object>> forbiddenField = request(HttpMethod.PATCH, "/api/v1/employees/me",
                1, employeeId, "EMPLOYEE", Map.of("active", false));
        assertEquals(HttpStatus.BAD_REQUEST, forbiddenField.getStatusCode(), "Unsupported self-service fields must be rejected");

        punch(employeeId, "clock-in");
        punch(employeeId, "clock-out");
        punch(secondEmployeeId, "clock-in");
        punch(thirdEmployeeId, "clock-in");
        verify(punchPublisher, times(4)).publish(any(PunchEvent.class));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Dhaka"));
        AttendanceEntity firstRecord = awaitRecord(employeeId, today, true);
        AttendanceEntity secondRecord = awaitRecord(secondEmployeeId, today, false);
        AttendanceEntity thirdRecord = awaitRecord(thirdEmployeeId, today, false);
        assertEquals("PENDING", firstRecord.getStatus());
        assertNotNull(firstRecord.getClockInAtUtc());
        assertNotNull(firstRecord.getClockOutAtUtc());
        assertEquals(new BigDecimal("23.810300"), firstRecord.getClockInLatitude());

        ResponseEntity<List<Map<String, Object>>> pending = http.exchange("/api/v1/attendance/pending",
                HttpMethod.GET, new HttpEntity<>(headers(1, 1, "ADMIN")), new ParameterizedTypeReference<>() {});
        assertEquals(HttpStatus.OK, pending.getStatusCode());
        assertTrue(pending.getBody().stream().anyMatch(row -> ((Number) row.get("id")).longValue() == firstRecord.getId()));

        ResponseEntity<Map<String, Object>> decision = request(HttpMethod.PATCH,
                "/api/v1/attendance/" + firstRecord.getId() + "/decision", 1, 1, "ADMIN",
                Map.of("decision", "APPROVED"));
        assertEquals(HttpStatus.OK, decision.getStatusCode());
        assertEquals("APPROVED", attendance.findByTenantIdAndId(1, firstRecord.getId()).orElseThrow().getStatus());

        ResponseEntity<Map<String, Object>> bulk = request(HttpMethod.POST, "/api/v1/attendance/bulk-approve",
                1, 1, "ADMIN", Map.of("attendanceIds", List.of(secondRecord.getId())));
        assertEquals(HttpStatus.OK, bulk.getStatusCode());
        assertEquals(1, ((Number) bulk.getBody().get("updated")).intValue());
        assertEquals("APPROVED", attendance.findByTenantIdAndId(1, secondRecord.getId()).orElseThrow().getStatus());

        ResponseEntity<Map<String, Object>> rejection = request(HttpMethod.PATCH,
                "/api/v1/attendance/" + thirdRecord.getId() + "/decision", 1, 1, "ADMIN",
                Map.of("decision", "REJECTED"));
        assertEquals(HttpStatus.OK, rejection.getStatusCode());
        assertEquals("REJECTED", attendance.findByTenantIdAndId(1, thirdRecord.getId()).orElseThrow().getStatus());

        Map<String, Object> update = Map.of("officeId", 101, "employeeNumber", "U-" + UUID.randomUUID(),
                "firstName", "Updated", "lastName", "Employee", "email", "updated-" + UUID.randomUUID() + "@example.test",
                "phone", "+8801700000002", "active", true);
        ResponseEntity<Map<String, Object>> updated = request(HttpMethod.PUT, "/api/v1/employees/" + employeeId,
                1, 1, "ADMIN", update);
        assertEquals(HttpStatus.OK, updated.getStatusCode());
        assertEquals("Updated", updated.getBody().get("firstName"));

        ResponseEntity<Void> deleted = http.exchange("/api/v1/employees/" + employeeId, HttpMethod.DELETE,
                new HttpEntity<>(headers(1, 1, "ADMIN")), Void.class);
        assertEquals(HttpStatus.NO_CONTENT, deleted.getStatusCode());
        assertFalse(employees.findByTenantIdAndId(1, employeeId).orElseThrow().isActive(),
                "Delete preserves FK-linked attendance history by deactivating the employee");
    }

    @Test
    void selfPhoneChangesAreAuditedAtomicallyAndOnlyWhenTheNormalizedValueChanges() throws Exception {
        long employeeId = createEmployee("AUD-" + UUID.randomUUID(), "audit-" + UUID.randomUUID() + "@example.test");
        HttpHeaders changeHeaders = headers(1, employeeId, "EMPLOYEE");
        ResponseEntity<Map<String, Object>> changed = http.exchange("/api/v1/employees/me", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("phone", "  +8801700000044  "), changeHeaders),
                new ParameterizedTypeReference<>() {});
        assertEquals(HttpStatus.OK, changed.getStatusCode());
        assertEquals("+8801700000044", changed.getBody().get("phone"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND status = 'PENDING'", Integer.class, Long.toString(employeeId)));
        auditOutboxWorker.drain();

        // Repeating the normalized value must not add a duplicate phone-change entry.
        ResponseEntity<Map<String, Object>> unchanged = request(HttpMethod.PATCH, "/api/v1/employees/me",
                1, employeeId, "EMPLOYEE", Map.of("phone", "+8801700000044"));
        assertEquals(HttpStatus.OK, unchanged.getStatusCode());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND action = 'UPDATE'", Integer.class, Long.toString(employeeId)));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND status = 'DELIVERED'", Integer.class, Long.toString(employeeId)));
        auditOutboxWorker.drain();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ?", Integer.class, Long.toString(employeeId)));

        Map<String, Object> audit = jdbc.queryForMap("SELECT tenant_id, changed_fields, actor_type, actor_id, " +
                "actor_role, channel, correlation_id FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ?", Long.toString(employeeId));
        assertEquals(1L, ((Number) audit.get("tenant_id")).longValue());
        assertEquals("USER", audit.get("actor_type"));
        assertEquals(Long.toString(employeeId), audit.get("actor_id"));
        assertEquals("EMPLOYEE", audit.get("actor_role"));
        assertEquals("HTTP_API", audit.get("channel"));
        assertNotNull(audit.get("correlation_id"));
        assertEquals(audit.get("correlation_id"), UUID.fromString((String) audit.get("correlation_id")).toString());
        var fields = objectMapper.readTree((String) audit.get("changed_fields"));
        assertEquals("+8801700000000", fields.path("phone").path("old").asText());
        assertEquals("+8801700000044", fields.path("phone").path("new").asText());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 2 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ?", Integer.class, Long.toString(employeeId)));

        jdbc.execute("CREATE TRIGGER trg_test_reject_employee_outbox BEFORE INSERT ON audit_outbox " +
                "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced audit failure'");
        try {
            ResponseEntity<Map<String, Object>> failed = request(HttpMethod.PATCH, "/api/v1/employees/me",
                    1, employeeId, "EMPLOYEE", Map.of("phone", "+8801700000099"));
            assertTrue(failed.getStatusCode().is5xxServerError());
            assertEquals("+8801700000044", employees.findByTenantIdAndId(1, employeeId).orElseThrow().getPhone(),
                    "Audit insert failure must roll back the profile update");
        } finally {
            jdbc.execute("DROP TRIGGER trg_test_reject_employee_outbox");
        }

        ResponseEntity<Map<String, Object>> queued = request(HttpMethod.PATCH, "/api/v1/employees/me",
                1, employeeId, "EMPLOYEE", Map.of("phone", "+8801700000055"));
        assertEquals(HttpStatus.OK, queued.getStatusCode());
        jdbc.execute("CREATE TRIGGER trg_test_reject_audit_delivery BEFORE INSERT ON audit_log_entries " +
                "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced delivery failure'");
        try {
            auditOutboxWorker.drain();
            Map<String, Object> retry = jdbc.queryForMap("SELECT status, attempt_count, last_error FROM audit_outbox " +
                    "WHERE tenant_id = 1 AND entity_type = 'EMPLOYEE' AND record_id = ? ORDER BY id DESC LIMIT 1",
                    Long.toString(employeeId));
            assertEquals("PENDING", retry.get("status"));
            assertEquals(1, ((Number) retry.get("attempt_count")).intValue());
            assertTrue(((String) retry.get("last_error")).contains("forced delivery failure"));
            assertEquals("+8801700000055", employees.findByTenantIdAndId(1, employeeId).orElseThrow().getPhone(),
                    "A delivery failure must not undo the already durable profile update");
        } finally {
            jdbc.execute("DROP TRIGGER trg_test_reject_audit_delivery");
        }
        Long failedOutboxId = jdbc.queryForObject("SELECT id FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? ORDER BY id DESC LIMIT 1", Long.class,
                Long.toString(employeeId));
        for (int attempt = 0; attempt < 4; attempt++) {
            auditOutboxDeliveryService.recordFailure(failedOutboxId, "forced repeated delivery failure");
        }
        assertEquals("FAILED", jdbc.queryForObject("SELECT status FROM audit_outbox WHERE id = ?", String.class, failedOutboxId));
        auditOutboxDeliveryService.replayFailed(failedOutboxId);
        auditOutboxWorker.drain();
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ?", Integer.class, Long.toString(employeeId)));
    }

    @Test
    void concurrentWorkersClaimDifferentOutboxEvents() throws Exception {
        jdbc.update("DELETE FROM audit_outbox WHERE record_id LIKE 'parallel-%'");
        jdbc.update("DELETE FROM audit_log_entries WHERE record_id LIKE 'parallel-%'");
        auditOutboxWorker.drain();
        String suffix = UUID.randomUUID().toString();
        auditOutboxRepository.save(new AuditOutboxEntry(1, "EMPLOYEE", "parallel-a-" + suffix, "UPDATE",
                "{\"phone\":{\"old\":null,\"new\":\"a\"}}", "USER", "1", "EMPLOYEE", "HTTP_API", suffix));
        auditOutboxRepository.save(new AuditOutboxEntry(1, "EMPLOYEE", "parallel-b-" + suffix, "UPDATE",
                "{\"phone\":{\"old\":null,\"new\":\"b\"}}", "USER", "1", "EMPLOYEE", "HTTP_API", suffix));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE correlation_id = ? " +
                "AND status = 'PENDING' AND next_attempt_at_utc <= UTC_TIMESTAMP(6)", Integer.class, suffix));
        jdbc.execute("CREATE TRIGGER trg_test_pause_audit_delivery BEFORE INSERT ON audit_log_entries " +
                "FOR EACH ROW BEGIN DO SLEEP(1); END");
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> { start.await(); return auditOutboxDeliveryService.deliverNext(); });
            var second = pool.submit(() -> { start.await(); return auditOutboxDeliveryService.deliverNext(); });
            start.countDown();
            assertTrue(first.get());
            assertTrue(second.get());
        } finally {
            pool.shutdownNow();
            jdbc.execute("DROP TRIGGER trg_test_pause_audit_delivery");
        }
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE correlation_id = ?", Integer.class, suffix));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE correlation_id = ? AND status = 'DELIVERED'", Integer.class, suffix));
    }

    @AfterEach
    void cleanTestRows() {
        if (createdEmployeeIds.isEmpty()) return;
        jdbc.update("DELETE FROM attendance_records WHERE tenant_id = 1 AND employee_id IN (" +
                String.join(",", createdEmployeeIds.stream().map(id -> "?").toList()) + ")",
                createdEmployeeIds.toArray());
        employees.deleteAllById(createdEmployeeIds);
    }

    private long createEmployee(String number, String email) {
        Map<String, Object> body = Map.of("officeId", 101, "employeeNumber", number,
                "firstName", "API", "lastName", "Test", "email", email, "phone", "+8801700000000", "active", true);
        ResponseEntity<Map<String, Object>> response = request(HttpMethod.POST, "/api/v1/employees", 1, 1, "ADMIN", body);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        long id = ((Number) response.getBody().get("id")).longValue();
        createdEmployeeIds.add(id);
        return id;
    }

    private void punch(long employeeId, String type) {
        Map<String, Object> body = Map.of("officeId", 101, "latitude", 23.8103,
                "longitude", 90.4125, "accuracyMeters", 8.0);
        ResponseEntity<Map<String, Object>> response = request(HttpMethod.POST,
                "/api/v1/attendance/" + type, 1, employeeId, "EMPLOYEE", body);
        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertEquals("QUEUED", response.getBody().get("status"));
    }

    private AttendanceEntity awaitRecord(long employeeId, LocalDate day, boolean expectClockOut) throws Exception {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            AttendanceEntity result = attendance.findByTenantIdAndEmployeeIdAndWorkDate(1, employeeId, day).orElse(null);
            if (result != null && result.getClockInAtUtc() != null && (!expectClockOut || result.getClockOutAtUtc() != null)) {
                return result;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Kafka consumer did not persist punch event for employee " + employeeId);
    }

    private ResponseEntity<Map<String, Object>> request(HttpMethod method, String path, long tenantId,
            long actorId, String role, Object body) {
        return http.exchange(path, method, new HttpEntity<>(body, headers(tenantId, actorId, role)),
                new ParameterizedTypeReference<>() {});
    }

    private HttpHeaders headers(long tenantId, long actorId, String role) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Tenant-Id", Long.toString(tenantId));
        headers.set("X-Actor-Id", Long.toString(actorId));
        headers.set("X-Actor-Role", role);
        return headers;
    }
}
