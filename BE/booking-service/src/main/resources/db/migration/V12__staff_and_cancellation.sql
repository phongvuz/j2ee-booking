ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN ('ADMIN', 'STAFF', 'CLIENT'));

ALTER TABLE trips DROP CONSTRAINT trips_status_check;
ALTER TABLE trips ADD CONSTRAINT trips_status_check
    CHECK (status IN ('DRAFT', 'OPEN', 'DEPARTED', 'COMPLETED', 'CANCELLING', 'CANCELLED'));

ALTER TABLE payment_receipts DROP CONSTRAINT payment_receipts_status_check;
ALTER TABLE payment_receipts
    ADD COLUMN refund_reference VARCHAR(120),
    ADD COLUMN resolved_at TIMESTAMPTZ,
    ADD CONSTRAINT payment_receipts_status_check CHECK (status IN ('PAID', 'REVIEW', 'REFUNDED')),
    ADD CONSTRAINT payment_receipts_refund_check CHECK
        (status <> 'REFUNDED' OR (refund_reference IS NOT NULL AND resolved_at IS NOT NULL AND staff_subject IS NOT NULL));
