package com.innovace.attendance_service.audit.controller;

import com.innovace.attendance_service.audit.dto.AuditHistoryResponse;
import com.innovace.attendance_service.audit.service.AuditQueryService;
import com.innovace.attendance_service.common.IdentityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ActorRole;
import com.innovace.attendance_service.common.ApiException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {
    private final AuditQueryService auditQueryService;
    private final IdentityService identityService;

    public AuditController(AuditQueryService auditQueryService, IdentityService identityService) {
        this.auditQueryService = auditQueryService;
        this.identityService = identityService;
    }

    @GetMapping
    public AuditHistoryResponse employeeHistory(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
            @RequestHeader(name = "X-Actor-Id", required = false) Long identityActorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role,
            @RequestParam(required = false) String entityType, @RequestParam(required = false) String recordId,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromUtc,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toUtc,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        ActorContext actor = identityService.resolve(tenantId, identityActorId, role);
        if (actor.role() != ActorRole.ADMIN) throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
        if (recordId != null && recordId.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "recordId must not be blank");
        if (fromUtc != null && toUtc != null && !fromUtc.isBefore(toUtc)) throw new ApiException(HttpStatus.BAD_REQUEST, "fromUtc must be before toUtc");
        return auditQueryService.search(actor, entityType, recordId, actorId, fromUtc, toUtc, page, size);
    }
}
