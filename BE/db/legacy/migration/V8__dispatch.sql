ALTER TABLE employees
    ADD COLUMN email VARCHAR(254),
    ADD COLUMN department VARCHAR(100),
    ADD COLUMN avatar TEXT,
    ADD COLUMN identity_card VARCHAR(40),
    ADD COLUMN address VARCHAR(300),
    ADD COLUMN start_date DATE,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
CREATE UNIQUE INDEX employees_email_unique ON employees (lower(email)) WHERE email IS NOT NULL;

ALTER TABLE trips
    ADD COLUMN driver_id BIGINT REFERENCES employees(id),
    ADD COLUMN ends_at TIMESTAMPTZ;
CREATE INDEX trips_active_driver ON trips(driver_id) WHERE status IN ('OPEN','DEPARTED');
CREATE INDEX trips_active_bus ON trips(bus_id) WHERE status IN ('OPEN','DEPARTED');
