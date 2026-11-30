package com.innovace.attendance_service.scheduler.controller;

import com.innovace.attendance_service.scheduler.service.LateSchedulerService;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"local", "test"})
@RequestMapping("/api/v1/scheduler/late-detection")
public class SchedulerFailureInjectionController {
    private final LateSchedulerService scheduler;
    public SchedulerFailureInjectionController(LateSchedulerService scheduler) { this.scheduler = scheduler; }
    @PostMapping("/failure-injection")
    public Map<String, String> failNextWorkItem() {
        scheduler.injectFailure();
        return Map.of("status", "ARMED", "scope", "next claimed work item");
    }
}
