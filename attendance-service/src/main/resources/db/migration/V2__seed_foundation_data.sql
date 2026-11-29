INSERT INTO tenants (id, name) VALUES
    (1, 'Northstar Group'),
    (2, 'Harbor Works'),
    (3, 'Juniper Labs');

INSERT INTO offices (id, tenant_id, office_code, name, timezone) VALUES
    (101, 1, 'DHK', 'Dhaka Office', 'Asia/Dhaka'),
    (102, 1, 'LON', 'London Office', 'Europe/London'),
    (201, 2, 'NYC', 'New York Office', 'America/New_York'),
    (202, 2, 'TYO', 'Tokyo Office', 'Asia/Tokyo'),
    (301, 3, 'SYD', 'Sydney Office', 'Australia/Sydney');

INSERT INTO office_working_days (tenant_id, office_id, day_of_week)
SELECT office.tenant_id, office.id, weekdays.day_of_week
FROM offices AS office
CROSS JOIN (
    SELECT 1 AS day_of_week UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5
) AS weekdays;

INSERT INTO employees (tenant_id, office_id, employee_number, first_name, last_name, email)
VALUES
    (1, 101, 'EMP-0001', 'Office', 'Admin 1', 'admin1@example.test'),
    (1, 102, 'EMP-0002', 'Office', 'Admin 2', 'admin2@example.test'),
    (2, 201, 'EMP-0003', 'Office', 'Admin 3', 'admin3@example.test'),
    (2, 202, 'EMP-0004', 'Office', 'Admin 4', 'admin4@example.test'),
    (3, 301, 'EMP-0005', 'Office', 'Admin 5', 'admin5@example.test');

INSERT INTO employees (tenant_id, office_id, employee_number, first_name, last_name, email)
SELECT
    office.tenant_id,
    office.id,
    CONCAT('EMP-', LPAD(sequence.employee_number, 4, '0')),
    'Sample',
    CONCAT('Employee ', sequence.employee_number),
    CONCAT('employee', sequence.employee_number, '@example.test')
FROM (
    SELECT ones.digit + tens.digit * 10 + hundreds.digit * 100 + 1 AS employee_number
    FROM (SELECT 0 AS digit UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) AS ones
    CROSS JOIN (SELECT 0 AS digit UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) AS tens
    CROSS JOIN (SELECT 0 AS digit UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) AS hundreds
) AS sequence
JOIN offices AS office ON office.id = CASE MOD(sequence.employee_number - 1, 5)
    WHEN 0 THEN 101 WHEN 1 THEN 102 WHEN 2 THEN 201 WHEN 3 THEN 202 ELSE 301 END
WHERE sequence.employee_number BETWEEN 6 AND 1000;

INSERT INTO office_admins (tenant_id, office_id, employee_id)
SELECT employee.tenant_id, employee.office_id, employee.id
FROM employees AS employee
WHERE employee.employee_number IN ('EMP-0001', 'EMP-0002', 'EMP-0003', 'EMP-0004', 'EMP-0005');

INSERT INTO attendance_records (
    tenant_id, office_id, employee_id, work_date, status,
    clock_in_at_utc, clock_out_at_utc,
    clock_in_latitude, clock_in_longitude, clock_in_accuracy_meters,
    clock_out_latitude, clock_out_longitude, clock_out_accuracy_meters
)
SELECT
    employee.tenant_id,
    employee.office_id,
    employee.id,
    DATE_SUB(CURRENT_DATE(), INTERVAL dates.day_offset DAY),
    CASE MOD(employee.id + dates.day_offset, 10)
        WHEN 0 THEN 'ABSENT'
        WHEN 1 THEN 'PENDING'
        WHEN 2 THEN 'REJECTED'
        WHEN 3 THEN 'LATE'
        ELSE 'PRESENT'
    END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) = 0 THEN NULL
         ELSE TIMESTAMP(DATE_SUB(CURRENT_DATE(), INTERVAL dates.day_offset DAY), MAKETIME(8, MOD(employee.id, 45), 0)) END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) IN (0, 1) THEN NULL
         ELSE TIMESTAMP(DATE_SUB(CURRENT_DATE(), INTERVAL dates.day_offset DAY), MAKETIME(16, MOD(employee.id, 45), 0)) END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) = 0 THEN NULL ELSE office_location.latitude + MOD(employee.id, 100) / 10000 END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) = 0 THEN NULL ELSE office_location.longitude + MOD(employee.id, 100) / 10000 END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) = 0 THEN NULL ELSE 8.00 + MOD(employee.id, 20) END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) IN (0, 1) THEN NULL ELSE office_location.latitude + MOD(employee.id, 100) / 10000 END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) IN (0, 1) THEN NULL ELSE office_location.longitude + MOD(employee.id, 100) / 10000 END,
    CASE WHEN MOD(employee.id + dates.day_offset, 10) IN (0, 1) THEN NULL ELSE 8.00 + MOD(employee.id, 20) END
FROM employees AS employee
JOIN offices AS office ON office.tenant_id = employee.tenant_id AND office.id = employee.office_id
JOIN (
    SELECT 0 AS day_offset UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3
    UNION ALL SELECT 4 UNION ALL SELECT 5 UNION ALL SELECT 6
) AS dates
JOIN office_working_days AS working_day
    ON working_day.tenant_id = office.tenant_id
    AND working_day.office_id = office.id
    AND working_day.day_of_week = WEEKDAY(DATE_SUB(CURRENT_DATE(), INTERVAL dates.day_offset DAY)) + 1
JOIN (
    SELECT 101 AS office_id, 23.8103 AS latitude, 90.4125 AS longitude UNION ALL
    SELECT 102, 51.5072, -0.1276 UNION ALL
    SELECT 201, 40.7128, -74.0060 UNION ALL
    SELECT 202, 35.6762, 139.6503 UNION ALL
    SELECT 301, -33.8688, 151.2093
) AS office_location ON office_location.office_id = office.id;
