ALTER TABLE orders ADD COLUMN paid_at TIMESTAMPTZ;
-- Old rows have no payment timestamp. The documented historical estimate uses booking time in Vietnam.
UPDATE orders SET paid_at = booking_date AT TIME ZONE 'Asia/Ho_Chi_Minh'
WHERE status = 'PAID' OR refund_amount > 0;
CREATE INDEX orders_paid_at ON orders(paid_at) WHERE paid_at IS NOT NULL;
CREATE INDEX orders_refund_time ON orders(refund_confirmed_at) WHERE refund_confirmed_at IS NOT NULL;
