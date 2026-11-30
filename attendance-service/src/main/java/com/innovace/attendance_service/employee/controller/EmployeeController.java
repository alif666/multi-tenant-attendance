package com.innovace.attendance_service.employee.controller;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.common.IdentityService;
import com.innovace.attendance_service.employee.dto.EmployeeCreateRequest;
import com.innovace.attendance_service.employee.dto.EmployeeResponse;
import com.innovace.attendance_service.employee.dto.EmployeeUpdateRequest;
import com.innovace.attendance_service.employee.dto.SelfProfileUpdateRequest;
import com.innovace.attendance_service.employee.service.EmployeeService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeController {
    private final EmployeeService employeeService;
    private final IdentityService identityService;

    public EmployeeController(EmployeeService employeeService, IdentityService identityService) {
        this.employeeService = employeeService;
        this.identityService = identityService;
    }

    @GetMapping("/me")
    public EmployeeResponse getSelf(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                    @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                    @RequestHeader(name = "X-Actor-Role", required = false) String role) {
        return employeeService.getSelf(identityService.resolve(tenantId, actorId, role));
    }

    @PatchMapping("/me")
    public EmployeeResponse updateSelf(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                       @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                       @RequestHeader(name = "X-Actor-Role", required = false) String role,
                                       @Valid @RequestBody SelfProfileUpdateRequest request) {
        return employeeService.updateSelf(identityService.resolve(tenantId, actorId, role), request);
    }

    @GetMapping
    public List<EmployeeResponse> list(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                      @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                      @RequestHeader(name = "X-Actor-Role", required = false) String role) {
        return employeeService.list(identityService.resolve(tenantId, actorId, role));
    }

    @GetMapping("/{employeeId}")
    public EmployeeResponse get(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                @RequestHeader(name = "X-Actor-Role", required = false) String role,
                                @PathVariable long employeeId) {
        return employeeService.get(identityService.resolve(tenantId, actorId, role), employeeId);
    }

    @PostMapping
    public ResponseEntity<EmployeeResponse> create(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                                    @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                                    @RequestHeader(name = "X-Actor-Role", required = false) String role,
                                                    @Valid @RequestBody EmployeeCreateRequest request) {
        EmployeeResponse created = employeeService.create(identityService.resolve(tenantId, actorId, role), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{employeeId}")
    public EmployeeResponse update(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                   @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                   @RequestHeader(name = "X-Actor-Role", required = false) String role,
                                   @PathVariable long employeeId,
                                   @Valid @RequestBody EmployeeUpdateRequest request) {
        return employeeService.update(identityService.resolve(tenantId, actorId, role), employeeId, request);
    }

    @DeleteMapping("/{employeeId}")
    public ResponseEntity<Void> delete(@RequestHeader(name = "X-Tenant-Id", required = false) Long tenantId,
                                        @RequestHeader(name = "X-Actor-Id", required = false) Long actorId,
                                        @RequestHeader(name = "X-Actor-Role", required = false) String role,
                                        @PathVariable long employeeId) {
        employeeService.delete(identityService.resolve(tenantId, actorId, role), employeeId);
        return ResponseEntity.noContent().build();
    }
}
