package com.innovace.attendance_service.scheduler.controller;

import com.innovace.attendance_service.common.IdentityService;
import com.innovace.attendance_service.scheduler.service.LateSchedulerService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/scheduler/late-detection")
public class LateSchedulerController {
    private final LateSchedulerService scheduler;
    private final IdentityService identity;
    public LateSchedulerController(LateSchedulerService scheduler, IdentityService identity){this.scheduler=scheduler;this.identity=identity;}

    @GetMapping("/job")
    public Map<String,Object> metadata(@RequestHeader(name="X-Tenant-Id",required=false) Long tenant,
        @RequestHeader(name="X-Actor-Id",required=false) Long actor,@RequestHeader(name="X-Actor-Role",required=false) String role){return scheduler.metadata(identity.resolve(tenant,actor,role));}

    @GetMapping("/runs")
    public List<Map<String,Object>> runs(@RequestHeader(name="X-Tenant-Id",required=false) Long tenant,
        @RequestHeader(name="X-Actor-Id",required=false) Long actor,@RequestHeader(name="X-Actor-Role",required=false) String role){return scheduler.runs(identity.resolve(tenant,actor,role));}

    @GetMapping("/runs/{runId}")
    public Map<String,Object> run(@RequestHeader(name="X-Tenant-Id",required=false) Long tenant,
        @RequestHeader(name="X-Actor-Id",required=false) Long actor,@RequestHeader(name="X-Actor-Role",required=false) String role,@PathVariable long runId){
        var context=identity.resolve(tenant,actor,role);
        return scheduler.runDetails(context,runId);
    }

    @PostMapping("/runs")
    public Map<String,Object> trigger(@RequestHeader(name="X-Tenant-Id",required=false) Long tenant,
        @RequestHeader(name="X-Actor-Id",required=false) Long actor,@RequestHeader(name="X-Actor-Role",required=false) String role){return scheduler.trigger(identity.resolve(tenant,actor,role));}

    @PostMapping("/runs/{runId}/retry")
    public Map<String,Object> retry(@RequestHeader(name="X-Tenant-Id",required=false) Long tenant,
        @RequestHeader(name="X-Actor-Id",required=false) Long actor,@RequestHeader(name="X-Actor-Role",required=false) String role,@PathVariable long runId){return scheduler.retry(identity.resolve(tenant,actor,role),runId);}
}
