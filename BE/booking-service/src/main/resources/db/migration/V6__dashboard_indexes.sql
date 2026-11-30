CREATE INDEX idx_payment_receipts_paid_at ON payment_receipts (paid_at)
    WHERE status = 'PAID' AND method <> 'DEMO';
CREATE INDEX idx_ticket_cancellations_refunded_at ON ticket_cancellations (refunded_at)
    WHERE refunded_at IS NOT NULL;
CREATE INDEX idx_order_seats_first_sold_at ON order_seats (first_sold_at)
    WHERE first_sold_at IS NOT NULL;
CREATE INDEX idx_orders_booking_date_id ON orders (booking_date DESC, id DESC);
