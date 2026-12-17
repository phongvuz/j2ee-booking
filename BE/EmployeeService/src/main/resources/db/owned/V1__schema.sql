CREATE TABLE employees (
    id              BIGSERIAL PRIMARY KEY,
    emp_code        VARCHAR(20)  NOT NULL UNIQUE,   -- VD: EMP-001
    name            VARCHAR(150) NOT NULL,
    role            VARCHAR(50)  NOT NULL,          -- Tài xế, Phụ xe, Văn phòng, Quản lý
    phone           VARCHAR(20)  NOT NULL UNIQUE,
    status          VARCHAR(30)  NOT NULL DEFAULT 'WORKING'
                    CHECK (status IN ('WORKING', 'ON_LEAVE', 'RESIGNED'))
);

ALTER TABLE employees
    ADD COLUMN email VARCHAR(254),
    ADD COLUMN department VARCHAR(100),
    ADD COLUMN avatar TEXT,
    ADD COLUMN identity_card VARCHAR(40),
    ADD COLUMN address VARCHAR(300),
    ADD COLUMN start_date DATE,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
CREATE UNIQUE INDEX employees_email_unique ON employees (lower(email)) WHERE email IS NOT NULL;

CREATE TABLE driver_guards (
    employee_id BIGINT PRIMARY KEY REFERENCES employees(id),
    token UUID NOT NULL,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
