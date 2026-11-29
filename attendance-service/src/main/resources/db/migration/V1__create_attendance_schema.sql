CREATE TABLE tenants (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(160) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_tenants_name (name)
) ENGINE=InnoDB;

CREATE TABLE offices (
    id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    office_code VARCHAR(40) NOT NULL,
    name VARCHAR(160) NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    late_after_local_time TIME NOT NULL DEFAULT '10:00:00',
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_offices_tenant_id_id (tenant_id, id),
    UNIQUE KEY uq_offices_tenant_code (tenant_id, office_code),
    CONSTRAINT fk_offices_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id)
) ENGINE=InnoDB;

CREATE TABLE office_working_days (
    tenant_id BIGINT NOT NULL,
    office_id BIGINT NOT NULL,
    day_of_week TINYINT UNSIGNED NOT NULL COMMENT 'ISO weekday: Monday=1 through Sunday=7',
    PRIMARY KEY (tenant_id, office_id, day_of_week),
    CONSTRAINT chk_working_day_iso CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT fk_working_days_office FOREIGN KEY (tenant_id, office_id)
        REFERENCES offices (tenant_id, id)
) ENGINE=InnoDB;

CREATE TABLE employees (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    office_id BIGINT NOT NULL,
    employee_number VARCHAR(40) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(254) NOT NULL,
    phone VARCHAR(40) NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_employees_tenant_id_id (tenant_id, id),
    UNIQUE KEY uq_employees_tenant_number (tenant_id, employee_number),
    UNIQUE KEY uq_employees_tenant_email (tenant_id, email),
    KEY ix_employees_tenant_office (tenant_id, office_id, active),
    CONSTRAINT fk_employees_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_employees_office FOREIGN KEY (tenant_id, office_id)
        REFERENCES offices (tenant_id, id)
) ENGINE=InnoDB;

CREATE TABLE office_admins (
    tenant_id BIGINT NOT NULL,
    office_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    assigned_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (tenant_id, office_id, employee_id),
    CONSTRAINT fk_office_admins_office FOREIGN KEY (tenant_id, office_id)
        REFERENCES offices (tenant_id, id),
    CONSTRAINT fk_office_admins_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES employees (tenant_id, id)
) ENGINE=InnoDB;

CREATE TABLE attendance_records (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    office_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    work_date DATE NOT NULL COMMENT 'Calendar date in the office timezone',
    status VARCHAR(24) NOT NULL,
    clock_in_at_utc DATETIME(6) NULL,
    clock_out_at_utc DATETIME(6) NULL,
    clock_in_latitude DECIMAL(9,6) NULL,
    clock_in_longitude DECIMAL(9,6) NULL,
    clock_in_accuracy_meters DECIMAL(8,2) NULL,
    clock_out_latitude DECIMAL(9,6) NULL,
    clock_out_longitude DECIMAL(9,6) NULL,
    clock_out_accuracy_meters DECIMAL(8,2) NULL,
    approved_by_employee_id BIGINT NULL,
    approved_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_attendance_tenant_id_id (tenant_id, id),
    UNIQUE KEY uq_attendance_employee_date (tenant_id, employee_id, work_date),
    KEY ix_attendance_approvals (tenant_id, office_id, work_date, status),
    CONSTRAINT chk_attendance_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'PRESENT', 'LATE', 'ABSENT')),
    CONSTRAINT chk_clock_in_latitude CHECK (clock_in_latitude IS NULL OR clock_in_latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_clock_in_longitude CHECK (clock_in_longitude IS NULL OR clock_in_longitude BETWEEN -180 AND 180),
    CONSTRAINT chk_clock_out_latitude CHECK (clock_out_latitude IS NULL OR clock_out_latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_clock_out_longitude CHECK (clock_out_longitude IS NULL OR clock_out_longitude BETWEEN -180 AND 180),
    CONSTRAINT fk_attendance_office FOREIGN KEY (tenant_id, office_id)
        REFERENCES offices (tenant_id, id),
    CONSTRAINT fk_attendance_employee FOREIGN KEY (tenant_id, employee_id)
        REFERENCES employees (tenant_id, id),
    CONSTRAINT fk_attendance_approver FOREIGN KEY (tenant_id, approved_by_employee_id)
        REFERENCES employees (tenant_id, id)
) ENGINE=InnoDB;
