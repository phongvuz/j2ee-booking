package TripService.trip.service;

import TripService.bus.entity.BusStatus;
import TripService.common.exception.BusinessConflictException;
import TripService.common.exception.InvalidRequestException;
import TripService.common.exception.ResourceNotFoundException;
import TripService.config.TripTimeConfig;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import TripService.trip.repository.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A trusted client supplies an unguessable owner token for one seat-selection session. */
@Service
@Transactional
public class SeatHoldService {
    private final TripRepository trips;
    private final JdbcClient db;
    private final Clock clock;

    public SeatHoldService(TripRepository trips, JdbcClient db, Clock clock) {
        this.trips = trips;
        this.db = db;
        this.clock = clock;
    }

    public Instant hold(long id, String seat, UUID owner) {
        Trip trip = lockTrip(id);
        Instant departure = trip.getDepartureDate().atTime(trip.getDepartureTime()).atZone(TripTimeConfig.VIETNAM).toInstant();
        Instant now = clock.instant();
        if (trip.getDriverId() == null || trip.getEndsAt() == null || trip.getStatus() != TripStatus.OPEN || trip.getBus().getStatus() != BusStatus.ACTIVE
                || !departure.isAfter(now) || trip.getEmptySeats() <= 0) {
            throw new BusinessConflictException("Trip is not bookable.");
        }
        if (!TripSeats.contains(trip.getBus(), seat)) throw new InvalidRequestException("Unknown seat on this bus.");
        boolean booked = db.sql("""
                SELECT EXISTS (SELECT 1 FROM order_seats WHERE trip_id = ? AND seat_code = ? AND status <> 'CANCELLED')
                """)
                .params(id, seat).query(Boolean.class).single();
        if (booked) throw new BusinessConflictException("Seat is already booked.");

        db.sql("DELETE FROM trip_seat_holds WHERE trip_id = ? AND expires_at <= statement_timestamp()")
                .param(id).update();
        int otherHeld = db.sql("SELECT count(*) FROM trip_seat_holds WHERE trip_id = ? AND owner_token = ? AND seat_code <> ?")
                .params(id, owner, seat).query(Integer.class).single();
        if (otherHeld >= 5) throw new BusinessConflictException("A session can hold up to five seats.");

        Instant expiry = now.plus(Duration.ofMinutes(5));
        if (expiry.isAfter(departure)) expiry = departure;
        int updated = db.sql("""
                INSERT INTO trip_seat_holds(trip_id, seat_code, owner_token, expires_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (trip_id, seat_code) DO UPDATE SET expires_at = excluded.expires_at
                WHERE trip_seat_holds.owner_token = excluded.owner_token
                """).params(id, seat, owner, OffsetDateTime.ofInstant(expiry, TripTimeConfig.VIETNAM)).update();
        if (updated == 0) throw new BusinessConflictException("Seat is held by another session.");
        return expiry;
    }

    public void release(long id, String seat, UUID owner) {
        lockTrip(id);
        db.sql("DELETE FROM trip_seat_holds WHERE trip_id = ? AND seat_code = ? AND owner_token = ?")
                .params(id, seat, owner).update();
    }

    public record SeatState(String seat, boolean booked, boolean mine) {}

    @Transactional(readOnly = true)
    public List<SeatState> availability(long tripId, UUID owner) {
        return db.sql("""
                SELECT seat_code, true AS booked, false AS mine FROM order_seats
                WHERE trip_id = :trip AND status <> 'CANCELLED'
                UNION ALL
                SELECT seat_code, false, COALESCE(owner_token = CAST(:owner AS uuid), false)
                FROM trip_seat_holds WHERE trip_id = :trip AND expires_at > statement_timestamp()
                """).param("trip", tripId).param("owner", owner, java.sql.Types.OTHER)
                .query((rs, row) -> new SeatState(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3))).list();
    }

    private Trip lockTrip(long id) {
        return trips.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Trip", id));
    }
}
