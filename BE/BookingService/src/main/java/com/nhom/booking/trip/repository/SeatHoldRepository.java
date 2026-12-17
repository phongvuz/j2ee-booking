package com.nhom.booking.trip.repository;

import com.nhom.booking.common.exception.DuplicateResourceException;
import com.nhom.booking.trip.entity.Trip;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SeatHoldRepository {
    private static final Pattern SEAT_CODE = Pattern.compile("([12])([ABC])([1-9][0-9]?)");
    private final JdbcClient db;

    public SeatHoldRepository(JdbcClient db) { this.db = db; }

    /** Booking giữ khóa chuyến tới khi lưu cả đơn và các thay đổi giữ ghế. */
    public void claimForBooking(Trip trip, List<String> seats, UUID owner, boolean requireHold) {
        for (String seat : seats) validateSeat(trip, seat);
        long tripId = trip.getId();
        List<UUID> owners = db.sql("""
                SELECT owner_token FROM trip_seat_holds WHERE trip_id = :trip AND seat_code IN (:seats)
                AND expires_at > statement_timestamp()
                """).param("trip", tripId).param("seats", seats).query(UUID.class).list();
        if (owners.stream().anyMatch(current -> !current.equals(owner))) {
            throw new DuplicateResourceException("Ghế đang được khách khác giữ.");
        }
        if (requireHold && owners.size() != seats.size()) {
            throw new DuplicateResourceException("Lượt giữ ghế đã hết hạn. Vui lòng chọn lại ghế.");
        }
        db.sql("DELETE FROM trip_seat_holds WHERE trip_id = :trip AND seat_code IN (:seats)")
                .param("trip", tripId).param("seats", seats).update();
    }

    public void validateSeat(Trip trip, String seat) {
        if (!"ABC_ROW_V1".equals(trip.getSeatLayoutVersion())) {
            throw new IllegalArgumentException("Sơ đồ xe chưa được hỗ trợ.");
        }
        int capacity = trip.getSeatCount();
        var match = SEAT_CODE.matcher(seat);
        if (!match.matches()) throw new IllegalArgumentException("Mã ghế không hợp lệ: " + seat);
        int number = Integer.parseInt(match.group(3));
        int index = (number - 1) * 3 + (match.group(2).charAt(0) - 'A');
        long rows = (capacity + 2L) / 3;
        int floor = number <= (rows + 1) / 2 ? 1 : 2;
        if (index >= capacity || floor != Integer.parseInt(match.group(1))) {
            throw new IllegalArgumentException("Ghế không thuộc sơ đồ xe: " + seat);
        }
    }
}
