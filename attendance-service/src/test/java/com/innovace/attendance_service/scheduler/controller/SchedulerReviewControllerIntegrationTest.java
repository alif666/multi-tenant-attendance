package com.innovace.attendance_service.scheduler.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"attendance.scheduler.enabled=false", "spring.kafka.listener.auto-startup=false"})
@ActiveProfiles({"integration", "test"})
@AutoConfigureTestRestTemplate
class SchedulerReviewControllerIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;

    @Test
    void localReviewRunPersistsSharedFailureAndPauseControlsForAssignedOffice() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Tenant-Id", "1");
        headers.set("X-Actor-Id", "1");
        headers.set("X-Actor-Role", "ADMIN");
        ResponseEntity<Map> response = http.exchange(
                "/api/v1/scheduler/late-detection/review-runs", HttpMethod.POST,
                new HttpEntity<>(Map.of("officeId", 101, "forcedFailures", 5,
                        "pauseFirstAttemptSeconds", 90), headers), Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        Map<?, ?> body = response.getBody();
        long runId = ((Number) body.get("id")).longValue();
        Map<String, Object> controls = jdbc.queryForMap(
                "SELECT forced_failures_remaining,pause_first_attempt_seconds FROM late_scheduler_runs WHERE id=? AND tenant_id=1",
                runId);
        assertEquals(5, ((Number) controls.get("forced_failures_remaining")).intValue());
        assertEquals(90, ((Number) controls.get("pause_first_attempt_seconds")).intValue());
        assertTrue(((Number) body.get("total_items")).intValue() >= 1);
    }
}
