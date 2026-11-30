CREATE TABLE late_scheduler_runs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    tenant_id BIGINT NOT NULL,
    run_key VARCHAR(80) NOT NULL,
    trigger_type VARCHAR(16) NOT NULL,
    triggered_by VARCHAR(128) NOT NULL,
    correlation_id VARCHAR(36) NOT NULL,
    scheduled_at_utc DATETIME(6) NOT NULL,
    started_at_utc DATETIME(6) NULL,
    completed_at_utc DATETIME(6) NULL,
    status VARCHAR(16) NOT NULL,
    total_items INT NOT NULL DEFAULT 0,
    completed_items INT NOT NULL DEFAULT 0,
    failed_items INT NOT NULL DEFAULT 0,
    instances JSON NOT NULL,
    PRIMARY KEY (id), UNIQUE KEY uq_late_run_tenant_key (tenant_id, run_key),
    KEY ix_late_run_tenant_time (tenant_id, scheduled_at_utc),
    CONSTRAINT fk_late_run_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id)
) ENGINE=InnoDB;

CREATE TABLE late_scheduler_work (
    id BIGINT NOT NULL AUTO_INCREMENT,
    run_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    office_id BIGINT NOT NULL,
    work_date DATE NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    next_attempt_at_utc DATETIME(6) NOT NULL,
    lease_owner VARCHAR(128) NULL,
    lease_until_utc DATETIME(6) NULL,
    last_error VARCHAR(2000) NULL,
    started_at_utc DATETIME(6) NULL,
    completed_at_utc DATETIME(6) NULL,
    PRIMARY KEY (id), UNIQUE KEY uq_late_work_scope (run_id, tenant_id, office_id, work_date),
    KEY ix_late_work_claim (status, next_attempt_at_utc, lease_until_utc),
    CONSTRAINT fk_late_work_run FOREIGN KEY (run_id) REFERENCES late_scheduler_runs(id),
    CONSTRAINT fk_late_work_office FOREIGN KEY (tenant_id, office_id) REFERENCES offices(tenant_id, id)
) ENGINE=InnoDB;
