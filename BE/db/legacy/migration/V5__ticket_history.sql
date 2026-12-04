ALTER TABLE trips ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'OPEN'
    CHECK (status IN ('OPEN', 'CLOSED'));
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

-- Chia theo đơn vị nhỏ nhất để tổng giá vé cũ luôn bằng tổng tiền đơn.
WITH prices AS (
    SELECT s.id, o.status, (o.total_price * 100)::BIGINT AS amount,
           COUNT(*) OVER (PARTITION BY o.id) AS seats,
           ROW_NUMBER() OVER (PARTITION BY o.id ORDER BY s.id) AS seat_number,
           receipt.paid_at, receipt.method
    FROM order_seats s
    JOIN orders o ON o.id = s.order_id
    LEFT JOIN LATERAL (
        SELECT paid_at, method
        FROM payment_receipts
        WHERE order_id = o.id AND status = 'PAID'
        ORDER BY paid_at, id
        LIMIT 1
    ) receipt ON o.status = 'PAID'
)
UPDATE order_seats s
SET status = p.status,
    unit_price = (p.amount / p.seats + CASE WHEN p.seat_number <= p.amount % p.seats THEN 1 ELSE 0 END) / 100.0,
    first_sold_at = CASE WHEN p.method <> 'DEMO' THEN p.paid_at END,
    last_paid_at = p.paid_at,
    payment_method = p.method
FROM prices p WHERE s.id = p.id;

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
