package com.innovace.attendance_service.employee.service;

import com.innovace.attendance_service.common.ActorContext;
import com.innovace.attendance_service.employee.dto.EmployeeCreateRequest;
import com.innovace.attendance_service.employee.dto.EmployeeResponse;
import com.innovace.attendance_service.employee.dto.EmployeeUpdateRequest;
import com.innovace.attendance_service.employee.dto.SelfProfileUpdateRequest;
import java.util.List;

public interface EmployeeService {
    EmployeeResponse getSelf(ActorContext actor);
    EmployeeResponse updateSelf(ActorContext actor, SelfProfileUpdateRequest request);
    List<EmployeeResponse> list(ActorContext actor);
    EmployeeResponse get(ActorContext actor, long employeeId);
    EmployeeResponse create(ActorContext actor, EmployeeCreateRequest request);
    EmployeeResponse update(ActorContext actor, long employeeId, EmployeeUpdateRequest request);
    void delete(ActorContext actor, long employeeId);
}
