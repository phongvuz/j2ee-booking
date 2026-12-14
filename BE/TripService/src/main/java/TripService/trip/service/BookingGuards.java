package TripService.trip.service;

import TripService.common.exception.BusinessConflictException;
import TripService.common.exception.ResourceNotFoundException;
import TripService.trip.entity.Trip;
import TripService.trip.repository.TripRepository;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingGuards {
    private final TripRepository trips;
    private final JdbcClient db;

    public BookingGuards(TripRepository trips, JdbcClient db) {
        this.trips = trips;
        this.db = db;
    }

    @Transactional
    public TripDetails acquire(long tripId, UUID token) {
        Trip trip = trips.findByIdForUpdate(tripId).orElseThrow(() -> new ResourceNotFoundException("chuyến xe", tripId));
        int matched = db.sql("""
                INSERT INTO booking_trip_guards(trip_id, token) VALUES (?, ?)
                ON CONFLICT (trip_id) DO UPDATE SET token = excluded.token
                WHERE booking_trip_guards.token = excluded.token
                """).params(tripId, token).update();
        if (matched == 0) throw busy();
        return TripDetails.from(trip);
    }

    @Transactional
    public void release(long tripId, UUID token) {
        db.sql("DELETE FROM booking_trip_guards WHERE trip_id = ? AND token = ?").params(tripId, token).update();
    }

    /** Phải khóa dòng trips trước để không có Booking xin khóa giữa bước kiểm tra và ghi. */
    public void requireIdle(long tripId) {
        if (db.sql("SELECT EXISTS (SELECT 1 FROM booking_trip_guards WHERE trip_id = ?)")
                .param(tripId).query(Boolean.class).single()) throw busy();
    }

    private BusinessConflictException busy() {
        return new BusinessConflictException("Chuyến đang được xử lý đơn hoặc giữ ghế. Vui lòng thử lại.");
    }
}
