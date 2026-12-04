ALTER TABLE trips ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'DRAFT';
ALTER TABLE trips DROP CONSTRAINT IF EXISTS trips_status_check;
UPDATE trips SET status = 'DRAFT' WHERE status = 'CLOSED';
ALTER TABLE trips ALTER COLUMN status SET DEFAULT 'DRAFT',
    ADD CONSTRAINT trips_status_check CHECK (status IN ('DRAFT','OPEN','DEPARTED','COMPLETED','CANCELLED'));

ALTER TABLE buses ADD COLUMN IF NOT EXISTS seat_layout_version VARCHAR(30) NOT NULL DEFAULT 'ABC_ROW_V1';

CREATE TABLE IF NOT EXISTS trip_seat_holds (
    trip_id BIGINT NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    seat_code VARCHAR(10) NOT NULL,
    owner_token UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (trip_id, seat_code)
);

-- Keep the original seat codes after cancellation releases order_seats for resale.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS original_seats TEXT;
UPDATE orders o SET original_seats = seats.codes
FROM (SELECT order_id, string_agg(seat_code, ',' ORDER BY seat_code) AS codes
      FROM order_seats GROUP BY order_id) seats
WHERE o.id = seats.order_id AND o.original_seats IS NULL;

-- NULL means the old cancellation has no reliable payment history.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_amount NUMERIC(12,2) CHECK (refund_amount >= 0);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_reference VARCHAR(120);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_confirmed_by VARCHAR(255);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS refund_confirmed_at TIMESTAMPTZ;
