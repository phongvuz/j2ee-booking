-- Thông tin hành trình cần để xem vé sau khi đã đặt.
CREATE TABLE trip_snapshots (
    id BIGINT PRIMARY KEY,
    trip_code VARCHAR(20) NOT NULL,
    departure VARCHAR(100) NOT NULL,
    destination VARCHAR(100) NOT NULL,
    departure_date DATE NOT NULL,
    departure_time TIME NOT NULL,
    price NUMERIC(12,2) NOT NULL
);

CREATE TABLE orders (
    id              BIGSERIAL PRIMARY KEY,
    pnr_code        VARCHAR(30)    NOT NULL UNIQUE, -- VD: NHAXE-1A2B3C (UNIQUE đã tự tạo index)
    customer_name   VARCHAR(150)   NOT NULL,
    customer_phone  VARCHAR(20)    NOT NULL,
    trip_id         BIGINT         NOT NULL,
    user_id         BIGINT,
    total_price     NUMERIC(12, 2) NOT NULL CHECK (total_price >= 0),
    status          VARCHAR(30)    NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'PAID', 'CANCELLED')),
    booking_date    TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_orders_trip
        FOREIGN KEY (trip_id) REFERENCES trip_snapshots(id)
        ON UPDATE CASCADE ON DELETE RESTRICT
);

CREATE TABLE order_seats (
    id              BIGSERIAL PRIMARY KEY,
    order_id        BIGINT      NOT NULL,
    trip_id         BIGINT      NOT NULL,
    seat_code       VARCHAR(10) NOT NULL,           -- VD: 1A1

    CONSTRAINT fk_os_order
        FOREIGN KEY (order_id) REFERENCES orders(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_os_trip
        FOREIGN KEY (trip_id) REFERENCES trip_snapshots(id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_trip_seat UNIQUE (trip_id, seat_code)
);
CREATE INDEX idx_orders_phone ON orders (customer_phone);
CREATE INDEX idx_orders_trip ON orders (trip_id);
CREATE INDEX idx_orders_user ON orders (user_id);
CREATE INDEX idx_order_seats_order ON order_seats (order_id);

ALTER TABLE orders ADD COLUMN processed_by VARCHAR(255);
ALTER TABLE orders ADD COLUMN customer_email VARCHAR(254);
ALTER TABLE orders ADD COLUMN expires_at TIMESTAMPTZ;

ALTER TABLE orders ALTER COLUMN expires_at SET NOT NULL;
CREATE INDEX idx_orders_pending_expiry ON orders (status, expires_at);

CREATE TABLE vnpay_attempts (
    reference  VARCHAR(32)   PRIMARY KEY,
    order_id   BIGINT        NOT NULL REFERENCES orders(id),
    amount     BIGINT        NOT NULL CHECK (amount > 0),
    expires_at TIMESTAMPTZ   NOT NULL
);

CREATE TABLE payment_receipts (
    id             VARCHAR(32)  PRIMARY KEY,
    order_id       BIGINT       NOT NULL REFERENCES orders(id),
    reference      VARCHAR(32)  REFERENCES vnpay_attempts(reference),
    method         VARCHAR(15)  NOT NULL CHECK (method IN ('VNPAY', 'CASH', 'BANK_TRANSFER')),
    amount         BIGINT       NOT NULL CHECK (amount > 0),
    status         VARCHAR(10)  NOT NULL CHECK (status IN ('PAID', 'REVIEW')),
    paid_at        TIMESTAMPTZ  NOT NULL,
    received_at    TIMESTAMPTZ  NOT NULL,
    staff_subject  VARCHAR(255)
);

CREATE INDEX idx_payment_receipts_status ON payment_receipts (status, received_at);

CREATE TABLE ticket_emails (
    order_id        BIGINT       PRIMARY KEY REFERENCES orders(id),
    recipient       VARCHAR(254) NOT NULL,
    pnr             VARCHAR(30)  NOT NULL,
    seat_codes      VARCHAR(100) NOT NULL,
    status          VARCHAR(10)  NOT NULL CHECK (status IN ('PENDING', 'RETRY', 'SENT')),
    attempts        INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_ticket_emails_queue ON ticket_emails (status, next_attempt_at);

ALTER TABLE orders ADD COLUMN payment_revision INTEGER NOT NULL DEFAULT 0;
ALTER TABLE vnpay_attempts ADD COLUMN order_revision INTEGER NOT NULL DEFAULT 0;

ALTER TABLE payment_receipts DROP CONSTRAINT payment_receipts_method_check;
ALTER TABLE payment_receipts ADD CHECK (method IN ('VNPAY', 'CASH', 'BANK_TRANSFER', 'DEMO'));

ALTER TABLE order_seats ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING', 'PAID', 'CANCELLED'));
ALTER TABLE order_seats ADD COLUMN unit_price NUMERIC(12, 2);
ALTER TABLE order_seats ADD COLUMN first_sold_at TIMESTAMPTZ;
ALTER TABLE order_seats ADD COLUMN last_paid_at TIMESTAMPTZ;
ALTER TABLE order_seats ADD COLUMN payment_method VARCHAR(15);

ALTER TABLE order_seats ALTER COLUMN unit_price SET NOT NULL;
ALTER TABLE order_seats ADD CHECK (unit_price >= 0);
ALTER TABLE order_seats DROP CONSTRAINT uq_trip_seat;
CREATE UNIQUE INDEX uq_active_trip_seat ON order_seats (trip_id, seat_code) WHERE status <> 'CANCELLED';

CREATE TABLE ticket_cancellations (
    id              BIGSERIAL PRIMARY KEY,
    ticket_id       BIGINT NOT NULL REFERENCES order_seats(id),
    previous_status VARCHAR(30) NOT NULL CHECK (previous_status IN ('PENDING', 'PAID')),
    previous_paid_at TIMESTAMPTZ,
    previous_payment_method VARCHAR(15),
    cancelled_at    TIMESTAMPTZ NOT NULL,
    cancelled_by    VARCHAR(255),
    refund_amount   BIGINT NOT NULL CHECK (refund_amount >= 0),
    refunded_at     TIMESTAMPTZ,
    refund_method   VARCHAR(15) CHECK (refund_method IN ('CASH', 'BANK_TRANSFER')),
    refunded_by     VARCHAR(255),
    restored_at     TIMESTAMPTZ,
    restored_by     VARCHAR(255)
);

CREATE INDEX idx_ticket_cancellations_ticket ON ticket_cancellations (ticket_id, id);

CREATE INDEX idx_payment_receipts_paid_at ON payment_receipts (paid_at)
    WHERE status = 'PAID' AND method <> 'DEMO';
CREATE INDEX idx_ticket_cancellations_refunded_at ON ticket_cancellations (refunded_at)
    WHERE refunded_at IS NOT NULL;
CREATE INDEX idx_order_seats_first_sold_at ON order_seats (first_sold_at)
    WHERE first_sold_at IS NOT NULL;
CREATE INDEX idx_orders_booking_date_id ON orders (booking_date DESC, id DESC);

CREATE TABLE trip_seat_holds (
    trip_id BIGINT NOT NULL,
    seat_code VARCHAR(10) NOT NULL,
    owner_token UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (trip_id, seat_code)
);


ALTER TABLE orders ADD COLUMN original_seats TEXT;
-- NULL means the old cancellation has no reliable payment history.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_amount NUMERIC(12,2) CHECK (refund_amount >= 0);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_reference VARCHAR(120);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_confirmed_by VARCHAR(255);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_confirmed_at TIMESTAMPTZ;

ALTER TABLE orders ADD COLUMN paid_at TIMESTAMPTZ;
CREATE INDEX orders_paid_at ON orders(paid_at) WHERE paid_at IS NOT NULL;
CREATE INDEX orders_refund_time ON orders(refund_confirmed_at) WHERE refund_confirmed_at IS NOT NULL;

ALTER TABLE ticket_emails ADD COLUMN message_body TEXT;

ALTER TABLE payment_receipts DROP CONSTRAINT payment_receipts_status_check;
ALTER TABLE payment_receipts
    ADD COLUMN refund_reference VARCHAR(120),
    ADD COLUMN resolved_at TIMESTAMPTZ,
    ADD CONSTRAINT payment_receipts_status_check CHECK (status IN ('PAID', 'REVIEW', 'REFUNDED')),
    ADD CONSTRAINT payment_receipts_refund_check CHECK
        (status <> 'REFUNDED' OR (refund_reference IS NOT NULL AND resolved_at IS NOT NULL AND staff_subject IS NOT NULL));
