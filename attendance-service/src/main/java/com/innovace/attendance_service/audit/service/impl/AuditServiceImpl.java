package com.innovace.attendance_service.audit.service.impl;

import com.innovace.attendance_service.audit.repository.AuditOutboxRepository;
import com.innovace.attendance_service.audit.domain.AuditOutboxEntry;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.audit.service.AuditOperationContext;
import com.innovace.attendance_service.common.ActorContext;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class AuditServiceImpl implements AuditService {
    private final AuditOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public AuditServiceImpl(AuditOutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public AuditOperationContext createOperationContext() {
        return new AuditOperationContext(UUID.randomUUID().toString());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordEmployeePhoneChange(ActorContext actor, long employeeId, String oldPhone,
                                          String newPhone, AuditOperationContext operationContext) {
        if (Objects.equals(oldPhone, newPhone)) return;

        Map<String, Object> phoneChange = new LinkedHashMap<>();
        phoneChange.put("old", oldPhone);
        phoneChange.put("new", newPhone);
        String changedFields = objectMapper.writeValueAsString(Map.of("phone", phoneChange));

        outboxRepository.save(new AuditOutboxEntry(actor.tenantId(), "EMPLOYEE", Long.toString(employeeId),
                "UPDATE", changedFields, "USER", Long.toString(actor.actorId()), actor.role().name(),
                "HTTP_API", operationContext.correlationId()));
    }
}
