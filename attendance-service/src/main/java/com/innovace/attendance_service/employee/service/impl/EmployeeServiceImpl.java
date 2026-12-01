package com.innovace.attendance_service.employee.service.impl;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.ActorRole;
import com.innovace.attendance_service.common.ApiException;
import com.innovace.attendance_service.audit.service.AuditService;
import com.innovace.attendance_service.employee.domain.EmployeeEntity;
import com.innovace.attendance_service.employee.dto.EmployeeCreateRequest;
import com.innovace.attendance_service.employee.dto.EmployeeResponse;
import com.innovace.attendance_service.employee.dto.EmployeeUpdateRequest;
import com.innovace.attendance_service.employee.dto.SelfProfileUpdateRequest;
import com.innovace.attendance_service.employee.repository.EmployeeRepository;
import com.innovace.attendance_service.employee.repository.OfficeAdminRepository;
import com.innovace.attendance_service.employee.repository.OfficeRepository;
import com.innovace.attendance_service.employee.service.EmployeeService;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class EmployeeServiceImpl implements EmployeeService {
    private final EmployeeRepository employeeRepository;
    private final OfficeRepository officeRepository;
    private final OfficeAdminRepository officeAdminRepository;
    private final AuditService auditService;

    public EmployeeServiceImpl(EmployeeRepository employeeRepository, OfficeRepository officeRepository,
                               OfficeAdminRepository officeAdminRepository, AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.officeRepository = officeRepository;
        this.officeAdminRepository = officeAdminRepository;
        this.auditService = auditService;
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeResponse getSelf(ActorContext actor) {
        return response(findEmployee(actor.tenantId(), actor.actorId()));
    }

    @Override
    public EmployeeResponse updateSelf(ActorContext actor, SelfProfileUpdateRequest request) {
        requireEmployee(actor);
        if (!request.getUnsupportedFields().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Self-service fields are limited to firstName, lastName, and phone");
        }
        if (request.getFirstName() == null && request.getLastName() == null && request.getPhone() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "At least one permitted profile field is required");
        }
        EmployeeEntity employee = findEmployee(actor.tenantId(), actor.actorId());
        Map<String, Object> changedFields = new LinkedHashMap<>();
        if (request.getFirstName() != null) {
            String newFirstName = requireNonBlank(request.getFirstName(), "firstName");
            addChange(changedFields, "firstName", employee.getFirstName(), newFirstName);
            employee.setFirstName(newFirstName);
        }
        if (request.getLastName() != null) {
            String newLastName = requireNonBlank(request.getLastName(), "lastName");
            addChange(changedFields, "lastName", employee.getLastName(), newLastName);
            employee.setLastName(newLastName);
        }
        if (request.getPhone() != null) {
            String newPhone = request.getPhone().isBlank() ? null : request.getPhone().trim();
            addChange(changedFields, "phone", employee.getPhone(), newPhone);
            employee.setPhone(newPhone);
        }
        EmployeeEntity saved = employeeRepository.save(employee);
        auditService.recordEmployeeChange(actor, saved.getId(), "UPDATE", changedFields,
                auditService.createOperationContext());
        return response(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EmployeeResponse> list(ActorContext actor) {
        requireAdmin(actor);
        List<Long> officeIds = officeAdminRepository.findOfficeIds(actor.tenantId(), actor.actorId());
        if (officeIds.isEmpty()) return List.of();
        return employeeRepository.findAllByTenantIdAndOfficeIdInOrderById(actor.tenantId(), officeIds).stream().map(this::response).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeResponse get(ActorContext actor, long employeeId) {
        requireAdmin(actor);
        EmployeeEntity employee = findEmployee(actor.tenantId(), employeeId);
        requireAdminOffice(actor, employee.getOfficeId());
        return response(employee);
    }

    @Override
    public EmployeeResponse create(ActorContext actor, EmployeeCreateRequest request) {
        requireAdmin(actor);
        requireAdminOffice(actor, request.officeId());
        ensureUnique(actor.tenantId(), request.employeeNumber(), request.email(), null);
        EmployeeEntity employee = new EmployeeEntity(actor.tenantId(), request.officeId(),
                request.employeeNumber().trim(), requireNonBlank(request.firstName(), "firstName"),
                requireNonBlank(request.lastName(), "lastName"), normalizeEmail(request.email()),
                request.phone() == null || request.phone().isBlank() ? null : request.phone().trim(),
                request.active() == null || request.active());
        EmployeeEntity saved = employeeRepository.save(employee);
        Map<String, Object> changedFields = new LinkedHashMap<>();
        addChange(changedFields, "officeId", null, saved.getOfficeId());
        addChange(changedFields, "employeeNumber", null, saved.getEmployeeNumber());
        addChange(changedFields, "firstName", null, saved.getFirstName());
        addChange(changedFields, "lastName", null, saved.getLastName());
        addChange(changedFields, "email", null, saved.getEmail());
        addChange(changedFields, "phone", null, saved.getPhone());
        addChange(changedFields, "active", null, saved.isActive());
        auditService.recordEmployeeChange(actor, saved.getId(), "CREATE", changedFields,
                auditService.createOperationContext());
        return response(saved);
    }

    @Override
    public EmployeeResponse update(ActorContext actor, long employeeId, EmployeeUpdateRequest request) {
        requireAdmin(actor);
        requireAdminOffice(actor, request.officeId());
        EmployeeEntity employee = findEmployee(actor.tenantId(), employeeId);
        requireAdminOffice(actor, employee.getOfficeId());
        ensureUnique(actor.tenantId(), request.employeeNumber(), request.email(), employeeId);
        Map<String, Object> changedFields = new LinkedHashMap<>();
        addChange(changedFields, "officeId", employee.getOfficeId(), request.officeId());
        addChange(changedFields, "employeeNumber", employee.getEmployeeNumber(), request.employeeNumber().trim());
        addChange(changedFields, "firstName", employee.getFirstName(), requireNonBlank(request.firstName(), "firstName"));
        addChange(changedFields, "lastName", employee.getLastName(), requireNonBlank(request.lastName(), "lastName"));
        addChange(changedFields, "email", employee.getEmail(), normalizeEmail(request.email()));
        addChange(changedFields, "phone", employee.getPhone(), request.phone() == null || request.phone().isBlank() ? null : request.phone().trim());
        addChange(changedFields, "active", employee.isActive(), request.active());
        employee.setOfficeId(request.officeId());
        employee.setEmployeeNumber(request.employeeNumber().trim());
        employee.setFirstName(requireNonBlank(request.firstName(), "firstName"));
        employee.setLastName(requireNonBlank(request.lastName(), "lastName"));
        employee.setEmail(normalizeEmail(request.email()));
        employee.setPhone(request.phone() == null || request.phone().isBlank() ? null : request.phone().trim());
        employee.setActive(request.active());
        EmployeeEntity saved = employeeRepository.save(employee);
        auditService.recordEmployeeChange(actor, saved.getId(), "UPDATE", changedFields,
                auditService.createOperationContext());
        return response(saved);
    }

    @Override
    public void delete(ActorContext actor, long employeeId) {
        requireAdmin(actor);
        EmployeeEntity employee = findEmployee(actor.tenantId(), employeeId);
        requireAdminOffice(actor, employee.getOfficeId());
        boolean oldActive = employee.isActive();
        // Attendance history has restrictive foreign keys; deactivation is the safe product delete.
        employee.setActive(false);
        EmployeeEntity saved = employeeRepository.save(employee);
        auditService.recordEmployeeDeactivation(actor, saved.getId(), oldActive, saved.isActive(),
                auditService.createOperationContext());
    }

    private EmployeeEntity findEmployee(long tenantId, long employeeId) {
        return employeeRepository.findByTenantIdAndId(tenantId, employeeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Employee not found"));
    }

    private void requireAdminOffice(ActorContext actor, long officeId) {
        if (officeRepository.findByTenantIdAndId(actor.tenantId(), officeId).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Office not found in tenant");
        }
        if (!officeAdminRepository.existsByTenantIdAndOfficeIdAndEmployeeId(actor.tenantId(), officeId, actor.actorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin is not assigned to this office");
        }
    }

    private void ensureUnique(long tenantId, String number, String email, Long currentId) {
        boolean numberUsed = employeeRepository.existsByTenantIdAndEmployeeNumber(tenantId, number.trim())
                && (currentId == null || !employeeRepository.findByTenantIdAndId(tenantId, currentId).orElseThrow().getEmployeeNumber().equalsIgnoreCase(number.trim()));
        boolean emailUsed = employeeRepository.existsByTenantIdAndEmail(tenantId, normalizeEmail(email))
                && (currentId == null || !employeeRepository.findByTenantIdAndId(tenantId, currentId).orElseThrow().getEmail().equalsIgnoreCase(normalizeEmail(email)));
        if (numberUsed || emailUsed) throw new ApiException(HttpStatus.CONFLICT, "Employee number or email is already in use in this tenant");
    }

    private void requireAdmin(ActorContext actor) {
        if (actor.role() != ActorRole.ADMIN) throw new ApiException(HttpStatus.FORBIDDEN, "Admin role required");
    }

    private void requireEmployee(ActorContext actor) {
        if (actor.role() != ActorRole.EMPLOYEE) throw new ApiException(HttpStatus.FORBIDDEN, "Employee role required");
    }

    private String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, field + " must not be blank");
        return value.trim();
    }

    private String normalizeEmail(String email) { return email.trim().toLowerCase(Locale.ROOT); }
    private void addChange(Map<String, Object> fields, String name, Object oldValue, Object newValue) {
        if (Objects.equals(oldValue, newValue)) return;
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("old", oldValue);
        change.put("new", newValue);
        fields.put(name, change);
    }
    private EmployeeResponse response(EmployeeEntity employee) { return EmployeeResponse.from(employee); }
}
