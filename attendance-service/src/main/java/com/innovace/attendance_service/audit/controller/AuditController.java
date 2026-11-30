package com.innovace.attendance_service.audit.controller;

import com.innovace.attendance_service.audit.dto.AuditHistoryResponse;
import com.innovace.attendance_service.audit.service.AuditQueryService;
import com.innovace.attendance_service.common.IdentityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
            @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
            @RequestHeader(name = "X-Actor-Role", required = false) String role,
            @RequestParam String entityType, @RequestParam long recordId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        if (!"EMPLOYEE".equalsIgnoreCase(entityType)) {
            throw new com.innovace.attendance_service.common.ApiException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Only EMPLOYEE history is supported");
        }
        return auditQueryService.employeeHistory(identityService.resolve(tenantId, actorId, role), recordId, page, size);
    }
}
