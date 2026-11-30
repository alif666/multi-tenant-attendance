DELIMITER $$
CREATE TRIGGER trg_employees_audit_self_phone_update
AFTER UPDATE ON employees
FOR EACH ROW
BEGIN
    IF COALESCE(@audit_capture, 0) = 1
       AND NOT (OLD.phone <=> NEW.phone) THEN
        IF @audit_tenant_id IS NULL
           OR @audit_actor_id IS NULL
           OR @audit_actor_role IS NULL
           OR @audit_channel IS NULL
           OR @audit_correlation_id IS NULL
           OR @audit_tenant_id <> NEW.tenant_id
           OR @audit_actor_id <> CAST(NEW.id AS CHAR)
           OR @audit_actor_role <> 'EMPLOYEE'
           OR @audit_channel <> 'HTTP_API'
           OR CHAR_LENGTH(TRIM(@audit_correlation_id)) = 0 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Incomplete or mismatched employee phone audit context';
        END IF;

        INSERT INTO audit_log_entries (
            tenant_id, entity_type, record_id, action, changed_fields,
            actor_type, actor_id, actor_role, occurred_at_utc, channel, correlation_id
        ) VALUES (
            NEW.tenant_id, 'EMPLOYEE', CAST(NEW.id AS CHAR), 'UPDATE',
            JSON_OBJECT('phone', JSON_OBJECT('old', OLD.phone, 'new', NEW.phone)),
            'USER', CAST(NEW.id AS CHAR), 'EMPLOYEE', UTC_TIMESTAMP(6),
            'HTTP_API', @audit_correlation_id
        );
    END IF;
END$$
DELIMITER ;
