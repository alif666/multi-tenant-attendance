package com.innovace.attendance_service.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "attendance_records")
public class AttendanceEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "tenant_id", nullable = false) private Long tenantId;
    @Column(name = "office_id", nullable = false) private Long officeId;
    @Column(name = "employee_id", nullable = false) private Long employeeId;
    @Column(name = "work_date", nullable = false) private LocalDate workDate;
    @Column(nullable = false, length = 24) private String status;
    @Column(name = "clock_in_at_utc") private LocalDateTime clockInAtUtc;
    @Column(name = "clock_out_at_utc") private LocalDateTime clockOutAtUtc;
    @Column(name = "clock_in_latitude", precision = 9, scale = 6) private BigDecimal clockInLatitude;
    @Column(name = "clock_in_longitude", precision = 9, scale = 6) private BigDecimal clockInLongitude;
    @Column(name = "clock_in_accuracy_meters", precision = 8, scale = 2) private BigDecimal clockInAccuracyMeters;
    @Column(name = "clock_out_latitude", precision = 9, scale = 6) private BigDecimal clockOutLatitude;
    @Column(name = "clock_out_longitude", precision = 9, scale = 6) private BigDecimal clockOutLongitude;
    @Column(name = "clock_out_accuracy_meters", precision = 8, scale = 2) private BigDecimal clockOutAccuracyMeters;
    @Column(name = "approved_by_employee_id") private Long decidedByEmployeeId;
    @Column(name = "approved_at_utc") private LocalDateTime decidedAtUtc;
    @Column(name = "created_at_utc", nullable = false) private LocalDateTime createdAtUtc;
    @Column(name = "updated_at_utc", nullable = false) private LocalDateTime updatedAtUtc;

    protected AttendanceEntity() {}

    public static AttendanceEntity clockedIn(long tenantId, long officeId, long employeeId, LocalDate date,
                                               LocalDateTime timestamp, BigDecimal latitude,
                                               BigDecimal longitude, BigDecimal accuracy) {
        AttendanceEntity record = new AttendanceEntity();
        record.tenantId = tenantId;
        record.officeId = officeId;
        record.employeeId = employeeId;
        record.workDate = date;
        record.status = "PENDING";
        record.clockInAtUtc = timestamp;
        record.clockInLatitude = latitude;
        record.clockInLongitude = longitude;
        record.clockInAccuracyMeters = accuracy;
        return record;
    }

    public void clockOut(LocalDateTime timestamp, BigDecimal latitude, BigDecimal longitude, BigDecimal accuracy) {
        this.clockOutAtUtc = timestamp;
        this.clockOutLatitude = latitude;
        this.clockOutLongitude = longitude;
        this.clockOutAccuracyMeters = accuracy;
    }

    public void clockIn(LocalDateTime timestamp, BigDecimal latitude, BigDecimal longitude, BigDecimal accuracy) {
        this.clockInAtUtc = timestamp;
        this.clockInLatitude = latitude;
        this.clockInLongitude = longitude;
        this.clockInAccuracyMeters = accuracy;
    }

    public void decide(String decision, long actorId, LocalDateTime atUtc) {
        this.status = decision;
        this.decidedByEmployeeId = actorId;
        this.decidedAtUtc = atUtc;
    }

    public void markPending() {
        this.status = "PENDING";
        this.decidedByEmployeeId = null;
        this.decidedAtUtc = null;
    }

    public void markLate() {
        this.status = "LATE";
        this.decidedByEmployeeId = null;
        this.decidedAtUtc = null;
    }

    @PrePersist void beforeInsert() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (createdAtUtc == null) createdAtUtc = now;
        updatedAtUtc = now;
    }
    @PreUpdate void beforeUpdate() { updatedAtUtc = LocalDateTime.now(ZoneOffset.UTC); }

    public Long getId() { return id; }
    public Long getTenantId() { return tenantId; }
    public Long getOfficeId() { return officeId; }
    public Long getEmployeeId() { return employeeId; }
    public LocalDate getWorkDate() { return workDate; }
    public String getStatus() { return status; }
    public LocalDateTime getClockInAtUtc() { return clockInAtUtc; }
    public LocalDateTime getClockOutAtUtc() { return clockOutAtUtc; }
    public BigDecimal getClockInLatitude() { return clockInLatitude; }
    public BigDecimal getClockInLongitude() { return clockInLongitude; }
    public BigDecimal getClockInAccuracyMeters() { return clockInAccuracyMeters; }
    public BigDecimal getClockOutLatitude() { return clockOutLatitude; }
    public BigDecimal getClockOutLongitude() { return clockOutLongitude; }
    public BigDecimal getClockOutAccuracyMeters() { return clockOutAccuracyMeters; }
    public Long getDecidedByEmployeeId() { return decidedByEmployeeId; }
    public LocalDateTime getDecidedAtUtc() { return decidedAtUtc; }
}
