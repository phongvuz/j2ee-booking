ALTER TABLE orders ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE orders ADD COLUMN processed_by VARCHAR(255);

UPDATE orders
SET customer_phone = '0' || substring(trim(customer_phone) from 4)
WHERE trim(customer_phone) ~ '^[+]84[0-9]{9}$';
