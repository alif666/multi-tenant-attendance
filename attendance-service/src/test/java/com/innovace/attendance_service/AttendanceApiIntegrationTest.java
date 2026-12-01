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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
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
@Execution(ExecutionMode.SAME_THREAD)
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
    private final List<Long> createdAttendanceIds = new ArrayList<>();
    private final List<String> createdAuditActorIds = new ArrayList<>();

    @BeforeEach
    void removePressureRowsLeftByOlderProbeRuns() {
        Long employeeId = jdbc.queryForObject("SELECT id FROM employees WHERE tenant_id=2 AND office_id=201 ORDER BY id LIMIT 1", Long.class);
        cleanupPriorTenantPressureRows(employeeId);
    }

    @Test
    void schedulerMetadataAndRunHistoryRequireAdminIdentity() {
        ResponseEntity<Map<String, Object>> metadata = request(HttpMethod.GET,
                "/api/v1/scheduler/late-detection/job", 1, 1, "ADMIN", null);
        assertEquals(HttpStatus.OK, metadata.getStatusCode());
        assertEquals("0 */15 * * * *", metadata.getBody().get("schedule"));
        assertEquals("UTC", metadata.getBody().get("timezone"));
        assertEquals(5, ((Number) metadata.getBody().get("maxAttempts")).intValue());

        ResponseEntity<List<Map<String, Object>>> runs = http.exchange("/api/v1/scheduler/late-detection/runs",
                HttpMethod.GET, new HttpEntity<>(headers(1, 1, "ADMIN")), new ParameterizedTypeReference<>() {});
        assertEquals(HttpStatus.OK, runs.getStatusCode());

        ResponseEntity<Map<String, Object>> employeeAccess = request(HttpMethod.GET,
                "/api/v1/scheduler/late-detection/job", 1, 6, "EMPLOYEE", null);
        assertEquals(HttpStatus.FORBIDDEN, employeeAccess.getStatusCode());
    }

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
    void deactivationAuditRemainsQueryableAndTenantScoped() throws Exception {
        long employeeId = createEmployee("DEL-" + UUID.randomUUID(), "deactivate-" + UUID.randomUUID() + "@example.test");
        ResponseEntity<Map<String, Object>> profile = request(HttpMethod.PATCH, "/api/v1/employees/me",
                1, employeeId, "EMPLOYEE", Map.of("phone", "+8801700000099"));
        assertEquals(HttpStatus.OK, profile.getStatusCode());
        jdbc.update("INSERT INTO attendance_records (tenant_id, office_id, employee_id, work_date, status) " +
                "VALUES (1, 101, ?, '2099-01-04', 'PENDING')", employeeId);
        assertEquals(HttpStatus.NO_CONTENT, http.exchange("/api/v1/employees/" + employeeId, HttpMethod.DELETE,
                new HttpEntity<>(headers(1, 1, "ADMIN")), Void.class).getStatusCode());
        auditOutboxWorker.drain();

        ResponseEntity<Map<String, Object>> history = request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + employeeId, 1, 1, "ADMIN", null);
        assertEquals(HttpStatus.OK, history.getStatusCode());
        Map<String, Object> body = history.getBody();
        assertEquals(3, ((Number) body.get("totalElements")).intValue());
        Map<String, Object> row = (Map<String, Object>) ((List<?>) body.get("items")).get(0);
        assertEquals("UPDATE", row.get("action"));
        assertEquals("1", row.get("actorId"));
        assertEquals("ADMIN", row.get("actorRole"));
        assertEquals("HTTP_API", row.get("channel"));
        assertNotNull(row.get("correlationId"));
        var fields = objectMapper.readTree((String) row.get("changedFields"));
        assertTrue(fields.path("active").path("old").asBoolean());
        assertFalse(fields.path("active").path("new").asBoolean());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM attendance_records WHERE tenant_id=1 " +
                "AND employee_id=? AND work_date='2099-01-04'", Integer.class, employeeId));

        assertEquals(HttpStatus.NO_CONTENT, http.exchange("/api/v1/employees/" + employeeId, HttpMethod.DELETE,
                new HttpEntity<>(headers(1, 1, "ADMIN")), Void.class).getStatusCode());
        auditOutboxWorker.drain();
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE entity_type='EMPLOYEE' " +
                "AND record_id=? AND status='DELIVERED'", Integer.class, Long.toString(employeeId)));
        assertEquals(HttpStatus.NOT_FOUND, request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + employeeId, 2, 3, "ADMIN", null).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + employeeId, 1, 2, "ADMIN", null).getStatusCode());
    }

    @Test
    void adminEmployeeCreateAndUpdateCaptureChangedFieldsAndActor() throws Exception {
        long employeeId = createEmployee("AC-" + UUID.randomUUID(), "create-audit-" + UUID.randomUUID() + "@example.test");
        String newFirstName = "Changed-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> update = Map.of("officeId", 101, "employeeNumber", "AU-" + UUID.randomUUID(),
                "firstName", newFirstName, "lastName", "Test", "email", "updated-audit-" + UUID.randomUUID() + "@example.test",
                "phone", "+8801700000005", "active", true);
        assertEquals(HttpStatus.OK, request(HttpMethod.PUT, "/api/v1/employees/" + employeeId,
                1, 1, "ADMIN", update).getStatusCode());
        auditOutboxWorker.drain();

        List<Map<String, Object>> outbox = jdbc.queryForList("SELECT action, changed_fields, actor_id, actor_role, channel, correlation_id " +
                "FROM audit_outbox WHERE tenant_id=1 AND entity_type='EMPLOYEE' AND record_id=? ORDER BY id",
                Long.toString(employeeId));
        assertEquals(List.of("CREATE", "UPDATE"), outbox.stream().map(row -> row.get("action")).toList());
        var createdFields = objectMapper.readTree((String) outbox.getFirst().get("changed_fields"));
        assertTrue(createdFields.path("firstName").path("old").isNull());
        assertEquals("API", createdFields.path("firstName").path("new").asText());
        assertEquals("1", outbox.getFirst().get("actor_id"));
        assertEquals("ADMIN", outbox.getFirst().get("actor_role"));
        assertEquals("HTTP_API", outbox.getFirst().get("channel"));
        assertNotNull(outbox.getFirst().get("correlation_id"));

        var updatedFields = objectMapper.readTree((String) outbox.get(1).get("changed_fields"));
        assertEquals("API", updatedFields.path("firstName").path("old").asText());
        assertEquals(newFirstName, updatedFields.path("firstName").path("new").asText());
        assertEquals("1", outbox.get(1).get("actor_id"));

        Map<String, Object> deliveredUpdate = jdbc.queryForMap("SELECT actor_id, actor_role, channel, correlation_id " +
                "FROM audit_log_entries WHERE tenant_id=1 AND entity_type='EMPLOYEE' AND record_id=? AND action='UPDATE'",
                Long.toString(employeeId));
        assertEquals("1", deliveredUpdate.get("actor_id"));
        assertEquals("ADMIN", deliveredUpdate.get("actor_role"));
        assertEquals("HTTP_API", deliveredUpdate.get("channel"));
        assertNotNull(deliveredUpdate.get("correlation_id"));
    }

    @Test
    void singleAttendanceDecisionCapturesStatusTransitionAndAdminActor() throws Exception {
        long employeeId = createEmployee("SD-" + UUID.randomUUID(), "decision-" + UUID.randomUUID() + "@example.test");
        jdbc.update("INSERT INTO attendance_records (tenant_id, office_id, employee_id, work_date, status) " +
                "VALUES (1, 101, ?, '2099-01-05', 'PENDING')", employeeId);
        Long attendanceId = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id=1 " +
                "AND employee_id=? AND work_date='2099-01-05'", Long.class, employeeId);
        createdAttendanceIds.add(attendanceId);
        jdbc.update("INSERT INTO attendance_records (tenant_id, office_id, employee_id, work_date, status) " +
                "VALUES (1, 101, ?, '2099-01-07', 'PENDING')", employeeId);
        Long approvedAttendanceId = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id=1 " +
                "AND employee_id=? AND work_date='2099-01-07'", Long.class, employeeId);
        createdAttendanceIds.add(approvedAttendanceId);

        ResponseEntity<Map<String, Object>> response = request(HttpMethod.PATCH,
                "/api/v1/attendance/" + attendanceId + "/decision", 1, 1, "ADMIN", Map.of("decision", "REJECTED"));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        ResponseEntity<Map<String, Object>> approval = request(HttpMethod.PATCH,
                "/api/v1/attendance/" + approvedAttendanceId + "/decision", 1, 1, "ADMIN", Map.of("decision", "APPROVED"));
        assertEquals(HttpStatus.OK, approval.getStatusCode());
        auditOutboxWorker.drain();
        Map<String, Object> entry = jdbc.queryForMap("SELECT changed_fields, actor_id, actor_role, channel, correlation_id " +
                "FROM audit_log_entries WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id=? " +
                "AND actor_id='1' ORDER BY id DESC LIMIT 1", Long.toString(attendanceId));
        var fields = objectMapper.readTree((String) entry.get("changed_fields"));
        assertEquals("PENDING", fields.path("status").path("old").asText());
        assertEquals("REJECTED", fields.path("status").path("new").asText());
        assertEquals("ADMIN", entry.get("actor_role"));
        assertEquals("HTTP_API", entry.get("channel"));
        assertNotNull(entry.get("correlation_id"));
        Map<String, Object> approvedEntry = jdbc.queryForMap("SELECT changed_fields, actor_role, channel, correlation_id " +
                "FROM audit_log_entries WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id=? " +
                "AND actor_id='1' ORDER BY id DESC LIMIT 1", Long.toString(approvedAttendanceId));
        var approvedFields = objectMapper.readTree((String) approvedEntry.get("changed_fields"));
        assertEquals("PENDING", approvedFields.path("status").path("old").asText());
        assertEquals("APPROVED", approvedFields.path("status").path("new").asText());
        assertEquals("ADMIN", approvedEntry.get("actor_role"));
        assertEquals("HTTP_API", approvedEntry.get("channel"));
        assertNotNull(approvedEntry.get("correlation_id"));
    }

    @Test
    void auditExplorerFiltersPaginateAndRespectAssignedOfficeScope() throws Exception {
        long employeeId = createEmployee("AF-" + UUID.randomUUID(), "filter-" + UUID.randomUUID() + "@example.test");
        String queryActor = "audit-" + UUID.randomUUID();
        createdAuditActorIds.add(queryActor);
        jdbc.update("INSERT INTO audit_log_entries (tenant_id, entity_type, record_id, action, changed_fields, actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id) " +
                "VALUES (1, 'EMPLOYEE', ?, 'UPDATE', JSON_OBJECT('phone', JSON_OBJECT('old','1','new','2')), 'USER', ?, 'ADMIN', '2025-01-01 12:00:00', 'HTTP_API', ?)",
                Long.toString(employeeId), queryActor, UUID.randomUUID().toString());
        jdbc.update("INSERT INTO audit_log_entries (tenant_id, entity_type, record_id, action, changed_fields, actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id) " +
                "VALUES (1, 'EMPLOYEE', ?, 'UPDATE', JSON_OBJECT('phone', JSON_OBJECT('old','2','new','3')), 'USER', ?, 'ADMIN', '2025-01-02 12:00:00', 'HTTP_API', ?)",
                Long.toString(employeeId), queryActor, UUID.randomUUID().toString());
        Long office101AttendanceId = createAttendanceInOffice(101);
        Long office102AttendanceId = createAttendanceInOffice(102);
        insertAttendanceAudit(office101AttendanceId, "2025-01-03 12:00:00", queryActor);
        insertAttendanceAudit(office102AttendanceId, "2025-01-03 13:00:00", queryActor);

        ResponseEntity<Map<String, Object>> firstPage = request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + employeeId + "&actorId=" + queryActor + "&fromUtc=2025-01-01T00:00:00&toUtc=2025-01-03T00:00:00&page=0&size=1",
                1, 1, "ADMIN", null);
        assertEquals(HttpStatus.OK, firstPage.getStatusCode());
        assertEquals(2, ((Number) firstPage.getBody().get("totalElements")).intValue());
        assertEquals(2, ((Number) firstPage.getBody().get("totalPages")).intValue());
        Map<String, Object> newest = (Map<String, Object>) ((List<?>) firstPage.getBody().get("items")).getFirst();
        assertEquals("2025-01-02T12:00:00", newest.get("occurredAtUtc"));

        ResponseEntity<Map<String, Object>> secondPage = request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + employeeId + "&actorId=" + queryActor + "&page=1&size=1",
                1, 1, "ADMIN", null);
        assertEquals("2025-01-01T12:00:00", ((Map<?, ?>) ((List<?>) secondPage.getBody().get("items")).getFirst()).get("occurredAtUtc"));

        ResponseEntity<Map<String, Object>> attendanceResults = request(HttpMethod.GET,
                "/api/v1/audit?entityType=ATTENDANCE&actorId=" + queryActor, 1, 1, "ADMIN", null);
        assertEquals(1, ((Number) attendanceResults.getBody().get("totalElements")).intValue(),
                "The office 102 entry must not be visible to an admin assigned only to office 101");
        ResponseEntity<Map<String, Object>> otherTenant = request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + employeeId, 2, 3, "ADMIN", null);
        assertEquals(HttpStatus.NOT_FOUND, otherTenant.getStatusCode(), "Cross-tenant employee history remains undiscoverable");

        long tenantTwoEmployeeId = jdbc.queryForObject("SELECT id FROM employees WHERE tenant_id=2 AND office_id=201 ORDER BY id LIMIT 1", Long.class);
        assertEquals(HttpStatus.NOT_FOUND, request(HttpMethod.GET,
                "/api/v1/audit?entityType=EMPLOYEE&recordId=" + tenantTwoEmployeeId, 1, 1, "ADMIN", null).getStatusCode());
        String tenantTwoActor = "busy-tenant-" + UUID.randomUUID();
        createdAuditActorIds.add(tenantTwoActor);
        jdbc.update("INSERT INTO audit_log_entries (tenant_id, entity_type, record_id, action, changed_fields, actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id) " +
                "VALUES (2, 'EMPLOYEE', ?, 'UPDATE', JSON_OBJECT('phone', JSON_OBJECT('old','1','new','2')), 'USER', ?, 'ADMIN', UTC_TIMESTAMP(6), 'HTTP_API', ?)",
                Long.toString(tenantTwoEmployeeId), tenantTwoActor, UUID.randomUUID().toString());
        ResponseEntity<Map<String, Object>> foreignActorFilter = request(HttpMethod.GET,
                "/api/v1/audit?actorId=" + tenantTwoActor + "&page=0&size=1", 1, 1, "ADMIN", null);
        assertEquals(0, ((Number) foreignActorFilter.getBody().get("totalElements")).intValue());
        assertTrue(((List<?>) foreignActorFilter.getBody().get("items")).isEmpty());
        ResponseEntity<Map<String, Object>> foreignActorPage = request(HttpMethod.GET,
                "/api/v1/audit?actorId=" + tenantTwoActor + "&page=4&size=1", 1, 1, "ADMIN", null);
        assertEquals(0, ((Number) foreignActorPage.getBody().get("totalElements")).intValue());
        assertTrue(((List<?>) foreignActorPage.getBody().get("items")).isEmpty());
    }

    @Test
    void tenantTwoAuditBacklogDoesNotLeakOrMateriallySlowTenantOneRequests() {
        long employeeId = createEmployee("L-" + UUID.randomUUID(), "load-test-" + UUID.randomUUID() + "@example.test");
        String foreignActor = "load-tenant-two-" + UUID.randomUUID();
        createdAuditActorIds.add(foreignActor);
        long tenantTwoEmployeeId = jdbc.queryForObject("SELECT id FROM employees WHERE tenant_id=2 AND office_id=201 ORDER BY id LIMIT 1", Long.class);
        cleanupPriorTenantPressureRows(tenantTwoEmployeeId);
        long[] queryBaseline = measureAuditQueries(foreignActor);
        long[] writeBaseline = measureProfileWrites(employeeId, 20);

        List<Integer> rows = java.util.stream.IntStream.range(0, 5000).boxed().toList();
        jdbc.batchUpdate("INSERT INTO audit_log_entries (tenant_id, entity_type, record_id, action, changed_fields, actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id) " +
                        "VALUES (2, 'EMPLOYEE', ?, 'UPDATE', JSON_OBJECT('syntheticLoad', JSON_OBJECT('old',null,'new',true)), 'USER', ?, 'ADMIN', UTC_TIMESTAMP(6), 'HTTP_API', ?)",
                rows, 500, (ps, index) -> {
                    ps.setString(1, Long.toString(tenantTwoEmployeeId));
                    ps.setString(2, foreignActor);
                    ps.setString(3, UUID.randomUUID().toString());
                });
        jdbc.batchUpdate("INSERT INTO audit_outbox (tenant_id, entity_type, record_id, action, changed_fields, actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id, status, attempt_count, next_attempt_at_utc) " +
                        "VALUES (2, 'EMPLOYEE', ?, 'UPDATE', JSON_OBJECT('syntheticLoad', JSON_OBJECT('old',null,'new',true)), 'USER', ?, 'EMPLOYEE', UTC_TIMESTAMP(6), 'HTTP_API', ?, 'PENDING', 0, UTC_TIMESTAMP(6))",
                rows, 500, (ps, index) -> {
                    ps.setString(1, Long.toString(tenantTwoEmployeeId));
                    ps.setString(2, foreignActor);
                    ps.setString(3, UUID.randomUUID().toString());
                });

        long[] queryUnderTenantTwoLoad = measureAuditQueries(foreignActor);
        long[] writeUnderTenantTwoLoad = measureProfileWrites(employeeId, 40);
        long queryBaselineP95 = percentile95(queryBaseline);
        long queryLoadedP95 = percentile95(queryUnderTenantTwoLoad);
        long writeBaselineP95 = percentile95(writeBaseline);
        long writeLoadedP95 = percentile95(writeUnderTenantTwoLoad);
        System.out.printf("Audit isolation local probe: tenant 2 rows=5000; tenant 1 query p95 baseline=%dms loaded=%dms; " +
                        "tenant 1 profile-write p95 baseline=%dms loaded=%dms%n",
                queryBaselineP95, queryLoadedP95, writeBaselineP95, writeLoadedP95);
        assertTrue(queryLoadedP95 <= Math.max(queryBaselineP95 * 5, queryBaselineP95 + 100),
                "Tenant 2's 5,000-row audit backlog materially increased tenant 1 audit-query latency: " +
                        queryBaselineP95 + "ms -> " + queryLoadedP95 + "ms p95");
        assertTrue(writeLoadedP95 <= Math.max(writeBaselineP95 * 5, writeBaselineP95 + 100),
                "Tenant 2's 5,000-row outbox backlog materially increased tenant 1 audit-write request latency: " +
                        writeBaselineP95 + "ms -> " + writeLoadedP95 + "ms p95");
    }

    private long[] measureAuditQueries(String actorId) {
        for (int i = 0; i < 3; i++) {
            ResponseEntity<Map<String, Object>> warmup = request(HttpMethod.GET,
                    "/api/v1/audit?actorId=" + actorId + "&page=0&size=20", 1, 1, "ADMIN", null);
            assertEquals(HttpStatus.OK, warmup.getStatusCode());
        }
        long[] elapsed = new long[20];
        for (int i = 0; i < elapsed.length; i++) {
            long start = System.nanoTime();
            ResponseEntity<Map<String, Object>> response = request(HttpMethod.GET,
                    "/api/v1/audit?actorId=" + actorId + "&page=0&size=20", 1, 1, "ADMIN", null);
            elapsed[i] = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(0, ((Number) response.getBody().get("totalElements")).intValue());
        }
        return elapsed;
    }

    private void cleanupPriorTenantPressureRows(long tenantTwoEmployeeId) {
        // Remove only the exact synthetic signature used by the probe before it gained tagged fields/actor IDs.
        String predicate = "tenant_id=2 AND entity_type='EMPLOYEE' AND record_id=? AND actor_id=record_id " +
                "AND actor_role='EMPLOYEE' AND channel='HTTP_API' " +
                "AND JSON_UNQUOTE(JSON_EXTRACT(changed_fields, '$.phone.old'))='1' " +
                "AND JSON_UNQUOTE(JSON_EXTRACT(changed_fields, '$.phone.new'))='2'";
        jdbc.update("DELETE FROM audit_log_entries WHERE " + predicate, Long.toString(tenantTwoEmployeeId));
        jdbc.update("DELETE FROM audit_outbox WHERE " + predicate, Long.toString(tenantTwoEmployeeId));
    }

    private long[] measureProfileWrites(long employeeId, int startPhoneSuffix) {
        for (int i = 0; i < 3; i++) {
            ResponseEntity<Map<String, Object>> warmup = request(HttpMethod.PATCH, "/api/v1/employees/me",
                    1, employeeId, "EMPLOYEE", Map.of("phone", "+880170000" + (startPhoneSuffix + i)));
            assertEquals(HttpStatus.OK, warmup.getStatusCode());
        }
        long[] elapsed = new long[20];
        for (int i = 0; i < elapsed.length; i++) {
            long start = System.nanoTime();
            ResponseEntity<Map<String, Object>> response = request(HttpMethod.PATCH, "/api/v1/employees/me",
                    1, employeeId, "EMPLOYEE", Map.of("phone", "+880170000" + (startPhoneSuffix + i)));
            elapsed[i] = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertEquals(HttpStatus.OK, response.getStatusCode());
        }
        return elapsed;
    }

    private long percentile95(long[] values) {
        long[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        return sorted[(int) Math.ceil(sorted.length * 0.95) - 1];
    }

    private long createAttendanceInOffice(long officeId) {
        long employeeId = jdbc.queryForObject("SELECT id FROM employees WHERE tenant_id=1 AND office_id=? ORDER BY id LIMIT 1", Long.class, officeId);
        LocalDate workDate = LocalDate.of(2098, 1, (int) officeId % 27 + 1);
        while (jdbc.queryForObject("SELECT COUNT(*) FROM attendance_records WHERE tenant_id=1 AND employee_id=? AND work_date=?", Integer.class, employeeId, workDate) > 0)
            workDate = workDate.plusDays(1);
        jdbc.update("INSERT INTO attendance_records (tenant_id, office_id, employee_id, work_date, status) VALUES (1, ?, ?, ?, 'PENDING')",
                officeId, employeeId, workDate);
        long attendanceId = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id=1 AND employee_id=? AND work_date=?", Long.class, employeeId, workDate);
        createdAttendanceIds.add(attendanceId);
        return attendanceId;
    }

    private void insertAttendanceAudit(long attendanceId, String occurredAt, String actorId) {
        jdbc.update("INSERT INTO audit_log_entries (tenant_id, entity_type, record_id, action, changed_fields, actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id) " +
                "VALUES (1, 'ATTENDANCE', ?, 'UPDATE', JSON_OBJECT('status', JSON_OBJECT('old','PENDING','new','APPROVED')), 'USER', ?, 'ADMIN', ?, 'HTTP_API', ?)",
                Long.toString(attendanceId), actorId, occurredAt, UUID.randomUUID().toString());
    }

    @Test
    void queuedClockInAuditUsesEmployeeActorAndQueueConsumerChannel() throws Exception {
        long employeeId = createEmployee("QAI-" + UUID.randomUUID(), "queue-audit-" + UUID.randomUUID() + "@example.test");
        UUID eventId = UUID.randomUUID();
        LocalDate workDate = LocalDate.of(2099, 1, 3);
        PunchEvent event = new PunchEvent(eventId, 1, employeeId, 101, workDate,
                com.innovace.attendance_service.attendance.event.PunchType.CLOCK_IN,
                java.time.Instant.parse("2099-01-03T04:00:00Z"), new BigDecimal("23.810300"),
                new BigDecimal("90.412500"), new BigDecimal("8.00"));

        consumer.consume(objectMapper.writeValueAsString(event));
        Long attendanceId = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id = 1 " +
                "AND employee_id = ? AND work_date = ?", Long.class, employeeId, workDate);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'ATTENDANCE' AND record_id = ? AND correlation_id = ? AND actor_id = ? " +
                "AND actor_role = 'EMPLOYEE' AND channel = 'QUEUE_CONSUMER' AND status = 'PENDING'",
                Integer.class, Long.toString(attendanceId), eventId.toString(), Long.toString(employeeId)));

        auditOutboxWorker.drain();
        Map<String, Object> audit = jdbc.queryForMap("SELECT actor_type, actor_id, actor_role, channel, correlation_id " +
                "FROM audit_log_entries WHERE tenant_id = 1 AND entity_type = 'ATTENDANCE' AND record_id = ? " +
                "AND correlation_id = ?", Long.toString(attendanceId), eventId.toString());
        assertEquals("USER", audit.get("actor_type"));
        assertEquals(Long.toString(employeeId), audit.get("actor_id"));
        assertEquals("EMPLOYEE", audit.get("actor_role"));
        assertEquals("QUEUE_CONSUMER", audit.get("channel"));
        assertEquals(eventId.toString(), audit.get("correlation_id"));
    }

    @Test
    void queuedClockOutAuditUsesEmployeeActorAndQueueConsumerChannel() throws Exception {
        long employeeId = createEmployee("QAO-" + UUID.randomUUID(), "queue-out-" + UUID.randomUUID() + "@example.test");
        LocalDate workDate = LocalDate.of(2099, 1, 6);
        PunchEvent clockIn = new PunchEvent(UUID.randomUUID(), 1, employeeId, 101, workDate,
                com.innovace.attendance_service.attendance.event.PunchType.CLOCK_IN,
                java.time.Instant.parse("2099-01-06T04:00:00Z"), new BigDecimal("23.810300"),
                new BigDecimal("90.412500"), new BigDecimal("8.00"));
        consumer.consume(objectMapper.writeValueAsString(clockIn));
        Long attendanceId = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id=1 " +
                "AND employee_id=? AND work_date=?", Long.class, employeeId, workDate);
        createdAttendanceIds.add(attendanceId);

        UUID eventId = UUID.randomUUID();
        PunchEvent clockOut = new PunchEvent(eventId, 1, employeeId, 101, workDate,
                com.innovace.attendance_service.attendance.event.PunchType.CLOCK_OUT,
                java.time.Instant.parse("2099-01-06T12:00:00Z"), new BigDecimal("23.810400"),
                new BigDecimal("90.412600"), new BigDecimal("6.00"));
        consumer.consume(objectMapper.writeValueAsString(clockOut));
        consumer.consume(objectMapper.writeValueAsString(clockOut));
        auditOutboxWorker.drain();

        Map<String, Object> entry = jdbc.queryForMap("SELECT changed_fields, actor_type, actor_id, actor_role, channel, correlation_id " +
                "FROM audit_log_entries WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id=? AND correlation_id=?",
                Long.toString(attendanceId), eventId.toString());
        var fields = objectMapper.readTree((String) entry.get("changed_fields"));
        assertTrue(fields.path("clockOutAtUtc").path("new").asText().startsWith("2099-01-06T12:00:00"));
        assertEquals("USER", entry.get("actor_type"));
        assertEquals(Long.toString(employeeId), entry.get("actor_id"));
        assertEquals("EMPLOYEE", entry.get("actor_role"));
        assertEquals("QUEUE_CONSUMER", entry.get("channel"));
        assertEquals(eventId.toString(), entry.get("correlation_id"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id=1 " +
                "AND entity_type='ATTENDANCE' AND record_id=? AND correlation_id=?", Integer.class,
                Long.toString(attendanceId), eventId.toString()));
    }

    @Test
    void selfPhoneChangesAreAuditedAtomicallyAndOnlyWhenTheNormalizedValueChanges() throws Exception {
        long employeeId = createEmployee("AUD-" + UUID.randomUUID(), "audit-" + UUID.randomUUID() + "@example.test");
        HttpHeaders changeHeaders = headers(1, employeeId, "EMPLOYEE");
        String changedFirstName = "Profile-" + UUID.randomUUID().toString().substring(0, 8);
        ResponseEntity<Map<String, Object>> changed = http.exchange("/api/v1/employees/me", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("phone", "  +8801700000044  ", "firstName", changedFirstName), changeHeaders),
                new ParameterizedTypeReference<>() {});
        assertEquals(HttpStatus.OK, changed.getStatusCode());
        assertEquals("+8801700000044", changed.getBody().get("phone"));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND status = 'PENDING'", Integer.class, Long.toString(employeeId)));
        auditOutboxWorker.drain();

        // Repeating the normalized value must not add a duplicate phone-change entry.
        ResponseEntity<Map<String, Object>> unchanged = request(HttpMethod.PATCH, "/api/v1/employees/me",
                1, employeeId, "EMPLOYEE", Map.of("phone", "+8801700000044"));
        assertEquals(HttpStatus.OK, unchanged.getStatusCode());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND action = 'UPDATE'", Integer.class, Long.toString(employeeId)));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND status = 'DELIVERED'", Integer.class, Long.toString(employeeId)));
        auditOutboxWorker.drain();
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ?", Integer.class, Long.toString(employeeId)));

        Map<String, Object> audit = jdbc.queryForMap("SELECT tenant_id, changed_fields, actor_type, actor_id, " +
                "actor_role, channel, correlation_id FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'EMPLOYEE' AND record_id = ? AND action='UPDATE' ORDER BY id DESC LIMIT 1", Long.toString(employeeId));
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
        assertEquals("API", fields.path("firstName").path("old").asText());
        assertEquals(changedFirstName, fields.path("firstName").path("new").asText());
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
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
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

    @Test
    void bulkApprovingFiveHundredRecordsCreatesActorAttributedAuditRowsWithSharedCorrelation() {
        String suffix = UUID.randomUUID().toString();
        List<Long> bulkEmployeeIds = new ArrayList<>();
        jdbc.batchUpdate("INSERT INTO employees (tenant_id, office_id, employee_number, first_name, last_name, email) " +
                        "VALUES (1, 101, ?, 'Bulk', 'Approval', ?)",
                java.util.stream.LongStream.range(0, 500).boxed().toList(), 500,
                (ps, index) -> {
                    ps.setString(1, "B" + suffix.substring(0, 8) + "-" + index);
                    ps.setString(2, "bulk-" + suffix + "-" + index + "@example.test");
                });
        bulkEmployeeIds.addAll(jdbc.query("SELECT id FROM employees WHERE tenant_id = 1 AND employee_number LIKE ?",
                (rs, rowNum) -> rs.getLong(1), "B" + suffix.substring(0, 8) + "-%"));
        createdEmployeeIds.addAll(bulkEmployeeIds);
        jdbc.batchUpdate("INSERT INTO attendance_records (tenant_id, office_id, employee_id, work_date, status) " +
                        "VALUES (1, 101, ?, '2099-01-01', 'PENDING')", bulkEmployeeIds, 500,
                (ps, employeeId) -> ps.setLong(1, employeeId));
        List<Long> attendanceIds = jdbc.query("SELECT id FROM attendance_records WHERE tenant_id = 1 " +
                        "AND employee_id IN (" + String.join(",", java.util.Collections.nCopies(500, "?")) + ") " +
                        "AND work_date = '2099-01-01' ORDER BY id",
                (rs, rowNum) -> rs.getLong(1), bulkEmployeeIds.toArray());
        assertEquals(500, attendanceIds.size());

        ResponseEntity<Map<String, Object>> response = request(HttpMethod.POST,
                "/api/v1/attendance/bulk-approve", 1, 1, "ADMIN", Map.of("attendanceIds", attendanceIds));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(500, ((Number) response.getBody().get("updated")).intValue());
        String correlationId = jdbc.queryForObject("SELECT MIN(correlation_id) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'ATTENDANCE' AND correlation_id IS NOT NULL AND record_id IN (" +
                String.join(",", java.util.Collections.nCopies(500, "?")) + ")", String.class, attendanceIds.toArray());
        assertNotNull(correlationId);
        assertEquals(500, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE tenant_id = 1 " +
                "AND entity_type = 'ATTENDANCE' AND correlation_id = ? AND actor_id = '1' " +
                "AND actor_role = 'ADMIN' AND channel = 'HTTP_API' AND status = 'PENDING'", Integer.class, correlationId));
        int drainBatches = 0;
        while (drainBatches++ < 100 && jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox " +
                "WHERE correlation_id = ? AND status = 'PENDING'", Integer.class, correlationId) > 0) {
            auditOutboxWorker.drain();
        }
        assertEquals(500, jdbc.queryForObject("SELECT COUNT(*) FROM audit_log_entries WHERE tenant_id = 1 " +
                "AND entity_type = 'ATTENDANCE' AND correlation_id = ? AND actor_id = '1' " +
                "AND actor_role = 'ADMIN' AND channel = 'HTTP_API'", Integer.class, correlationId));
        Map<String, Object> audit = jdbc.queryForMap("SELECT changed_fields, actor_type FROM audit_log_entries " +
                "WHERE correlation_id = ? LIMIT 1", correlationId);
        assertEquals("USER", audit.get("actor_type"));
        assertEquals("PENDING", objectMapper.readTree((String) audit.get("changed_fields")).path("status").path("old").asText());
        assertEquals("APPROVED", objectMapper.readTree((String) audit.get("changed_fields")).path("status").path("new").asText());
    }

    @Test
    void bulkApprovalAndAuditEnqueueRollBackTogetherWhenOutboxInsertFails() {
        String suffix = UUID.randomUUID().toString();
        long employeeId = createEmployee("BF-" + suffix.substring(0, 8), "bulk-fail-" + suffix + "@example.test");
        jdbc.update("INSERT INTO attendance_records (tenant_id, office_id, employee_id, work_date, status) " +
                "VALUES (1, 101, ?, '2099-01-02', 'PENDING')", employeeId);
        Long attendanceId = jdbc.queryForObject("SELECT id FROM attendance_records WHERE tenant_id = 1 " +
                "AND employee_id = ? AND work_date = '2099-01-02'", Long.class, employeeId);
        jdbc.execute("CREATE TRIGGER trg_test_reject_bulk_outbox BEFORE INSERT ON audit_outbox " +
                "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced bulk audit failure'");
        try {
            ResponseEntity<Map<String, Object>> failed = request(HttpMethod.POST,
                    "/api/v1/attendance/bulk-approve", 1, 1, "ADMIN", Map.of("attendanceIds", List.of(attendanceId)));
            assertTrue(failed.getStatusCode().is5xxServerError());
            assertEquals("PENDING", jdbc.queryForObject("SELECT status FROM attendance_records WHERE tenant_id = 1 " +
                    "AND id = ?", String.class, attendanceId));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM audit_outbox WHERE entity_type = 'ATTENDANCE' " +
                    "AND record_id = ?", Integer.class, Long.toString(attendanceId)));
        } finally {
            jdbc.execute("DROP TRIGGER trg_test_reject_bulk_outbox");
        }
    }

    @Test
    void employeeCreateAndAuditEnqueueRollBackTogetherWhenOutboxInsertFails() {
        String suffix = UUID.randomUUID().toString();
        String employeeNumber = "CF-" + suffix.substring(0, 8);
        Map<String, Object> body = Map.of("officeId", 101, "employeeNumber", employeeNumber,
                "firstName", "Atomic", "lastName", "Audit", "email", "create-failure-" + suffix + "@example.test",
                "phone", "+8801700000042", "active", true);
        jdbc.execute("CREATE TRIGGER trg_test_reject_employee_outbox BEFORE INSERT ON audit_outbox " +
                "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced employee audit failure'");
        try {
            ResponseEntity<Map<String, Object>> response = request(HttpMethod.POST,
                    "/api/v1/employees", 1, 1, "ADMIN", body);
            assertTrue(response.getStatusCode().is5xxServerError());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM employees WHERE tenant_id=1 AND employee_number=?",
                    Integer.class, employeeNumber));
        } finally {
            jdbc.execute("DROP TRIGGER trg_test_reject_employee_outbox");
        }
    }

    @AfterEach
    void cleanTestRows() {
        if (!createdAuditActorIds.isEmpty()) {
            String ids = String.join(",", java.util.Collections.nCopies(createdAuditActorIds.size(), "?"));
            jdbc.update("DELETE FROM audit_log_entries WHERE actor_id IN (" + ids + ")", createdAuditActorIds.toArray());
            jdbc.update("DELETE FROM audit_outbox WHERE actor_id IN (" + ids + ")", createdAuditActorIds.toArray());
        }
        if (!createdAttendanceIds.isEmpty()) {
            String ids = String.join(",", java.util.Collections.nCopies(createdAttendanceIds.size(), "?"));
            jdbc.update("DELETE FROM audit_log_entries WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id IN (" + ids + ")", createdAttendanceIds.toArray());
            jdbc.update("DELETE FROM audit_outbox WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id IN (" + ids + ")", createdAttendanceIds.toArray());
        }
        if (!createdAttendanceIds.isEmpty()) jdbc.update("DELETE FROM attendance_records WHERE id IN (" +
                String.join(",", createdAttendanceIds.stream().map(id -> "?").toList()) + ")", createdAttendanceIds.toArray());
        if (!createdEmployeeIds.isEmpty()) {
            String ids = String.join(",", java.util.Collections.nCopies(createdEmployeeIds.size(), "?"));
            jdbc.update("DELETE FROM audit_log_entries WHERE tenant_id=1 AND entity_type='EMPLOYEE' AND record_id IN (" + ids + ")", createdEmployeeIds.stream().map(String::valueOf).toArray());
            jdbc.update("DELETE FROM audit_outbox WHERE tenant_id=1 AND entity_type='EMPLOYEE' AND record_id IN (" + ids + ")", createdEmployeeIds.stream().map(String::valueOf).toArray());
            jdbc.update("DELETE FROM audit_log_entries WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id IN " +
                    "(SELECT CAST(id AS CHAR) FROM attendance_records WHERE tenant_id=1 AND employee_id IN (" + ids + "))", createdEmployeeIds.toArray());
            jdbc.update("DELETE FROM audit_outbox WHERE tenant_id=1 AND entity_type='ATTENDANCE' AND record_id IN " +
                    "(SELECT CAST(id AS CHAR) FROM attendance_records WHERE tenant_id=1 AND employee_id IN (" + ids + "))", createdEmployeeIds.toArray());
            jdbc.update("DELETE FROM attendance_records WHERE tenant_id = 1 AND employee_id IN (" +
                    ids + ")", createdEmployeeIds.toArray());
            employees.deleteAllById(createdEmployeeIds);
        }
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
