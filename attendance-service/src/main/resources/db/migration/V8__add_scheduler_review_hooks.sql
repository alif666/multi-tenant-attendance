ALTER TABLE late_scheduler_runs
    ADD COLUMN forced_failures_remaining INT NOT NULL DEFAULT 0,
    ADD COLUMN pause_first_attempt_seconds INT NOT NULL DEFAULT 0;
