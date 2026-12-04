CREATE TABLE buses (
    id              BIGSERIAL PRIMARY KEY,
    bus_code        VARCHAR(20)  NOT NULL UNIQUE,   -- VD: BUS-001
    plate_number    VARCHAR(20)  NOT NULL UNIQUE,   -- VD: 51B-123.45
    type            VARCHAR(100) NOT NULL,          -- VD: Limousine 22 phòng
    seat_count      INT          NOT NULL CHECK (seat_count > 0),
    status          VARCHAR(30)  NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE'))
);

CREATE TABLE trips (
    id              BIGSERIAL PRIMARY KEY,
    trip_code       VARCHAR(20)    NOT NULL UNIQUE, -- VD: VN01
    bus_id          BIGINT         NOT NULL,
    departure       VARCHAR(100)   NOT NULL,        -- VD: SGN hoặc Hồ Chí Minh
    destination     VARCHAR(100)   NOT NULL,        -- VD: DLT hoặc Đà Lạt
    departure_date  DATE           NOT NULL,
    departure_time  TIME           NOT NULL,
    price           NUMERIC(12, 2) NOT NULL CHECK (price >= 0),

    CONSTRAINT fk_trips_bus
        FOREIGN KEY (bus_id) REFERENCES buses(id)
        ON UPDATE CASCADE ON DELETE RESTRICT
);

CREATE INDEX idx_trips_search ON trips (departure, destination, departure_date);
ALTER TABLE trips ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'DRAFT';
ALTER TABLE trips DROP CONSTRAINT IF EXISTS trips_status_check;
UPDATE trips SET status = 'DRAFT' WHERE status = 'CLOSED';
ALTER TABLE trips ALTER COLUMN status SET DEFAULT 'DRAFT',
    ADD CONSTRAINT trips_status_check CHECK (status IN ('DRAFT','OPEN','DEPARTED','COMPLETED','CANCELLED'));

ALTER TABLE buses ADD COLUMN IF NOT EXISTS seat_layout_version VARCHAR(30) NOT NULL DEFAULT 'ABC_ROW_V1';


ALTER TABLE trips
    ADD COLUMN driver_id BIGINT,
    ADD COLUMN ends_at TIMESTAMPTZ;
CREATE INDEX trips_active_driver ON trips(driver_id) WHERE status IN ('OPEN','DEPARTED');
CREATE INDEX trips_active_bus ON trips(bus_id) WHERE status IN ('OPEN','DEPARTED');

ALTER TABLE trips DROP CONSTRAINT trips_status_check;
ALTER TABLE trips ADD CONSTRAINT trips_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'DEPARTED', 'COMPLETED', 'CANCELLING', 'CANCELLED'));


CREATE TABLE booking_trip_guards (
    trip_id BIGINT PRIMARY KEY REFERENCES trips(id),
    token UUID NOT NULL,
    acquired_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
