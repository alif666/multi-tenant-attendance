package com.innovace.attendance_service.employee.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "office_admins")
@IdClass(OfficeAdminEntity.OfficeAdminId.class)
public class OfficeAdminEntity {
    @Id @Column(name = "tenant_id") private long tenantId;
    @Id @Column(name = "office_id") private long officeId;
    @Id @Column(name = "employee_id") private long employeeId;

    protected OfficeAdminEntity() {}

    public long getTenantId() { return tenantId; }
    public long getOfficeId() { return officeId; }
    public long getEmployeeId() { return employeeId; }

    public static class OfficeAdminId implements Serializable {
        public long tenantId;
        public long officeId;
        public long employeeId;

        public OfficeAdminId() {}
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof OfficeAdminId that)) return false;
            return tenantId == that.tenantId && officeId == that.officeId && employeeId == that.employeeId;
        }
        @Override public int hashCode() { return Objects.hash(tenantId, officeId, employeeId); }
    }
}
