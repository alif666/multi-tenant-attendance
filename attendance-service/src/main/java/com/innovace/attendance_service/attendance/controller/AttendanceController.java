package com.innovace.attendance_service.attendance.controller;

import com.innovace.attendance_service.attendance.dto.AttendanceResponse;
import com.innovace.attendance_service.attendance.dto.BulkApprovalRequest;
import com.innovace.attendance_service.attendance.dto.DecisionRequest;
import com.innovace.attendance_service.attendance.dto.PunchQueuedResponse;
import com.innovace.attendance_service.attendance.dto.PunchRequest;
import com.innovace.attendance_service.attendance.service.AttendanceService;
import com.innovace.attendance_service.common.IdentityService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/attendance")
public class AttendanceController {
    private final AttendanceService attendanceService;
    private final IdentityService identityService;

    public AttendanceController(AttendanceService attendanceService, IdentityService identityService) {
        this.attendanceService = attendanceService;
        this.identityService = identityService;
    }

    @PostMapping("/clock-in")
    public ResponseEntity<PunchQueuedResponse> clockIn(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role,
            @Valid @RequestBody PunchRequest request) {
        return ResponseEntity.accepted().body(attendanceService.clockIn(identityService.resolve(tenantId, actorId, role), request));
    }

    @PostMapping("/clock-out")
    public ResponseEntity<PunchQueuedResponse> clockOut(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role,
            @Valid @RequestBody PunchRequest request) {
        return ResponseEntity.accepted().body(attendanceService.clockOut(identityService.resolve(tenantId, actorId, role), request));
    }

    @GetMapping("/pending")
    public List<AttendanceResponse> pending(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role) {
        return attendanceService.pending(identityService.resolve(tenantId, actorId, role));
    }

    @PatchMapping("/{attendanceId}/decision")
    public AttendanceResponse decide(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role,
            @PathVariable long attendanceId, @Valid @RequestBody DecisionRequest request) {
        return attendanceService.decide(identityService.resolve(tenantId, actorId, role), attendanceId, request);
    }

    @PostMapping("/bulk-approve")
    public ResponseEntity<Map<String, Integer>> bulkApprove(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role,
            @Valid @RequestBody BulkApprovalRequest request) {
        int updated = attendanceService.bulkApprove(identityService.resolve(tenantId, actorId, role), request);
        return ResponseEntity.ok(Map.of("updated", updated));
    }
}
