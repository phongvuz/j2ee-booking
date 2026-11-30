ALTER TABLE orders ADD COLUMN customer_email VARCHAR(254);
ALTER TABLE orders ADD COLUMN expires_at TIMESTAMPTZ;

UPDATE orders AS o
SET expires_at = date_trunc('second', LEAST(o.booking_date + INTERVAL '15 minutes',
                          t.departure_date + t.departure_time)) AT TIME ZONE 'Asia/Ho_Chi_Minh'
FROM trips AS t
WHERE o.trip_id = t.id;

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
