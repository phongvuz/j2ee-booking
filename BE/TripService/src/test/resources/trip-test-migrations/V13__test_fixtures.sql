-- Chỉ dùng cho test Trip. Hai bảng dùng để mô phỏng phản hồi API Booking/Employee.
ALTER TABLE trips ALTER COLUMN empty_seats DROP NOT NULL;
CREATE TABLE booking_trip_guards (
    trip_id BIGINT PRIMARY KEY REFERENCES trips(id),
    token UUID NOT NULL
);
