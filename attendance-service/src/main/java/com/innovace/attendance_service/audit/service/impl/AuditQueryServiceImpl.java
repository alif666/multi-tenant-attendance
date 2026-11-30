package com.innovace.attendance_service.audit.service.impl;

import com.innovace.attendance_service.audit.dto.AuditEntryResponse;
import com.innovace.attendance_service.audit.dto.AuditHistoryResponse;
import com.innovace.attendance_service.audit.repository.AuditLogRepository;
import com.innovace.attendance_service.audit.repository.AuditSearchRepository;
import com.innovace.attendance_service.audit.service.AuditQueryService;
import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ActorRole;
import com.innovace.attendance_service.common.ApiException;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import java.util.List;
import java.time.LocalDateTime;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditQueryServiceImpl implements AuditQueryService {
    private final AuditLogRepository auditLogRepository;
    private final EmployeeRepository employeeRepository;
    private final OfficeAdminRepository officeAdminRepository;
    private final AuditSearchRepository auditSearchRepository;

    public AuditQueryServiceImpl(AuditLogRepository auditLogRepository, EmployeeRepository employeeRepository,
                                 OfficeAdminRepository officeAdminRepository, AuditSearchRepository auditSearchRepository) {
        this.auditLogRepository = auditLogRepository;
        this.employeeRepository = employeeRepository;
        this.officeAdminRepository = officeAdminRepository;
        this.auditSearchRepository = auditSearchRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public AuditHistoryResponse employeeHistory(ActorContext actor, long employeeId, int page, int size) {
        if (actor.role() != ActorRole.ADMIN) throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
        if (page < 0 || size < 1 || size > 100) throw new ApiException(HttpStatus.BAD_REQUEST, "page must be nonnegative and size must be between 1 and 100");
        var employee = employeeRepository.findByTenantIdAndId(actor.tenantId(), employeeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Employee not found"));
        if (!officeAdminRepository.existsByTenantIdAndOfficeIdAndEmployeeId(actor.tenantId(), employee.getOfficeId(), actor.actorId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Employee not found");
        }
        var result = auditLogRepository.findByTenantIdAndEntityTypeAndRecordIdOrderByOccurredAtUtcDescIdDesc(
                actor.tenantId(), "EMPLOYEE", Long.toString(employeeId),
                PageRequest.of(page, size, Sort.by("occurredAtUtc").descending().and(Sort.by("id").descending())));
        List<AuditEntryResponse> items = result.getContent().stream().map(AuditEntryResponse::from).toList();
        return new AuditHistoryResponse(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    @Transactional(readOnly = true)
    public AuditHistoryResponse search(ActorContext actor, String entityType, String recordId, String actorId,
                                       LocalDateTime fromUtc, LocalDateTime toUtc, int page, int size) {
        if (actor.role() != ActorRole.ADMIN) throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
        if (page < 0 || size < 1 || size > 100) throw new ApiException(HttpStatus.BAD_REQUEST, "page must be nonnegative and size must be between 1 and 100");
        String normalizedEntity = entityType == null ? null : entityType.trim().toUpperCase();
        if (normalizedEntity != null && !List.of("EMPLOYEE", "ATTENDANCE").contains(normalizedEntity))
            throw new ApiException(HttpStatus.BAD_REQUEST, "entityType must be EMPLOYEE or ATTENDANCE");
        if (recordId != null && !recordId.matches("\\d+")) throw new ApiException(HttpStatus.BAD_REQUEST, "recordId must be numeric");
        if ("EMPLOYEE".equals(normalizedEntity) && recordId != null) {
            long employeeId;
            try { employeeId = Long.parseLong(recordId); }
            catch (NumberFormatException e) { throw new ApiException(HttpStatus.BAD_REQUEST, "recordId is out of range"); }
            var employee = employeeRepository.findByTenantIdAndId(actor.tenantId(), employeeId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Employee not found"));
            if (!officeAdminRepository.existsByTenantIdAndOfficeIdAndEmployeeId(actor.tenantId(), employee.getOfficeId(), actor.actorId()))
                throw new ApiException(HttpStatus.NOT_FOUND, "Employee not found");
        }
        if (actorId != null && actorId.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "actorId must not be blank");
        if (fromUtc != null && toUtc != null && !fromUtc.isBefore(toUtc)) throw new ApiException(HttpStatus.BAD_REQUEST, "fromUtc must be before toUtc");
        long total = auditSearchRepository.count(actor.tenantId(), actor.actorId(), normalizedEntity, recordId, actorId, fromUtc, toUtc);
        var items = auditSearchRepository.find(actor.tenantId(), actor.actorId(), normalizedEntity, recordId, actorId,
                fromUtc, toUtc, size, Math.multiplyExact((long) page, size));
        int pages = (int) ((total + size - 1) / size);
        return new AuditHistoryResponse(items, page, size, total, pages);
    }
}
