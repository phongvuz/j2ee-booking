package TripService.trip.repository;

import TripService.common.exception.BusinessConflictException;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Reads Booking's rows after the caller has locked the trip. Both writers use this same trip lock. */
@Repository
public class TripSalesRepository {
    private final JdbcClient db;

    public TripSalesRepository(JdbcClient db) {
        this.db = db;
    }

    public record Ticket(String status, String seats, boolean needsRefundReview) {}

    public List<Ticket> tickets(long tripId) {
        try {
            return db.sql("""
                    SELECT status, original_seats, status = 'CANCELLED' AND refund_reference IS NULL
                           AND (refund_amount IS NULL OR refund_amount > 0) AS needs_review
                    FROM orders WHERE trip_id = ?
                    """).param(tripId).query((rs, row) -> new Ticket(rs.getString("status"),
                            rs.getString("original_seats"), rs.getBoolean("needs_review"))).list();
        } catch (DataAccessException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cannot verify tickets. Check the Booking connection and V3 migration.", failure);
        }
    }

    public boolean hasLiveHold(long tripId) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM trip_seat_holds
                    WHERE trip_id = ? AND expires_at > statement_timestamp())
                """).param(tripId).query(Boolean.class).single();
    }

    public void confirmRefund(long tripId, long orderId, String reference, String actor) {
        int updated = db.sql("""
                UPDATE orders SET refund_reference = ?, refund_confirmed_by = ?, refund_confirmed_at = CURRENT_TIMESTAMP
                WHERE id = ? AND trip_id = ? AND status = 'CANCELLED' AND refund_reference IS NULL
                  AND (refund_amount > 0 OR refund_amount IS NULL)
                """).params(reference, actor, orderId, tripId).update();
        if (updated == 0) {
            boolean alreadyConfirmed = db.sql("""
                    SELECT EXISTS(SELECT 1 FROM orders WHERE id = ? AND trip_id = ? AND refund_reference = ?)
                    """).params(orderId, tripId, reference).query(Boolean.class).single();
            if (!alreadyConfirmed) throw new BusinessConflictException("No matching outstanding refund for this order.");
        }
    }
}
