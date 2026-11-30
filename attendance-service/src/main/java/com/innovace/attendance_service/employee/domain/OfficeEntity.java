package com.innovace.attendance_service.employee.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;

@Entity
@Table(name = "offices")
public class OfficeEntity {
    @Id
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "office_code", nullable = false, length = 40)
    private String officeCode;
    @Column(nullable = false, length = 160)
    private String name;
    @Column(nullable = false, length = 64)
    private String timezone;
    @Column(name = "late_after_local_time", nullable = false)
    private LocalTime lateAfterLocalTime;

    protected OfficeEntity() {}
    public Long getId() { return id; }
    public Long getTenantId() { return tenantId; }
    public String getTimezone() { return timezone; }
    public LocalTime getLateAfterLocalTime() { return lateAfterLocalTime; }
}
