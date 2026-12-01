package com.innovace.attendance_service.scheduler.controller;

import com.innovace.attendance_service.common.IdentityService;
import com.innovace.attendance_service.scheduler.service.LateSchedulerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Local-only controls for deterministic scheduler acceptance scenarios. */
@RestController
@Profile({"local", "test"})
@RequestMapping("/api/v1/scheduler/late-detection")
public class SchedulerReviewController {
    private final LateSchedulerService scheduler;
    private final IdentityService identity;

    public SchedulerReviewController(LateSchedulerService scheduler, IdentityService identity) {
        this.scheduler = scheduler;
        this.identity = identity;
    }

    @PostMapping("/review-runs")
    public Map<String, Object> createReviewRun(
            @RequestHeader("X-Tenant-Id") Long tenantId,
            @RequestHeader("X-Actor-Id") Long actorId,
            @RequestHeader("X-Actor-Role") String role,
            @Valid @RequestBody ReviewRunRequest request) {
        return scheduler.triggerReview(identity.resolve(tenantId, actorId, role), request.officeId(),
                request.forcedFailures(), request.pauseFirstAttemptSeconds());
    }

    public record ReviewRunRequest(
            @Min(1) long officeId,
            @Min(0) @Max(5) int forcedFailures,
            @Min(0) @Max(90) int pauseFirstAttemptSeconds) {}
}
