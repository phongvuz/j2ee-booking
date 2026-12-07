package com.nhom.booking.trip.repository;

import com.nhom.booking.common.exception.InvalidStateException;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Các số liệu và khoản hoàn thuộc database Booking. */
@Repository
public class BookingSalesRepository {
    private final JdbcClient db;

    public BookingSalesRepository(JdbcClient db) {
        this.db = db;
    }

    public record Ticket(String status, String seats, boolean needsRefundReview) {}

    public List<Ticket> tickets(long tripId) {
        return db.sql("""
                    SELECT o.status, o.original_seats,
                           EXISTS (SELECT 1 FROM payment_receipts r WHERE r.order_id = o.id AND r.status = 'REVIEW')
                           OR CASE WHEN EXISTS (
                               SELECT 1 FROM order_seats s WHERE s.order_id = o.id
                           ) THEN EXISTS (
                               SELECT 1 FROM order_seats s JOIN ticket_cancellations c ON c.ticket_id = s.id
                               WHERE s.order_id = o.id AND c.refund_amount > 0
                                 AND c.refunded_at IS NULL AND c.restored_at IS NULL
                           ) ELSE o.status = 'CANCELLED' AND o.refund_reference IS NULL
                               AND (o.refund_amount IS NULL OR o.refund_amount > 0) END AS needs_review
                    FROM orders o WHERE o.trip_id = ?
                    """).param(tripId).query((rs, row) -> new Ticket(rs.getString("status"),
                            rs.getString("original_seats"), rs.getBoolean("needs_review"))).list();

    }

    public boolean hasLiveHold(long tripId) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM trip_seat_holds
                    WHERE trip_id = ? AND expires_at > statement_timestamp())
                """).param(tripId).query(Boolean.class).single();
    }

    public void releaseHolds(long tripId) {
        db.sql("DELETE FROM trip_seat_holds WHERE trip_id = ?").param(tripId).update();
    }

    public void confirmRefund(long tripId, long orderId, String reference, String actor) {
        int updated = db.sql("""
                UPDATE orders SET refund_reference = ?, refund_confirmed_by = ?, refund_confirmed_at = CURRENT_TIMESTAMP
                WHERE id = ? AND trip_id = ? AND status = 'CANCELLED' AND refund_reference IS NULL
                  AND (refund_amount > 0 OR refund_amount IS NULL)
                  AND NOT EXISTS (SELECT 1 FROM order_seats s WHERE s.order_id = orders.id)
                """).params(reference, actor, orderId, tripId).update();
        if (updated == 0) {
            boolean alreadyConfirmed = db.sql("""
                    SELECT EXISTS(SELECT 1 FROM orders WHERE id = ? AND trip_id = ? AND refund_reference = ?)
                    """).params(orderId, tripId, reference).query(Boolean.class).single();
            if (!alreadyConfirmed) throw new InvalidStateException("Đơn này không có khoản chờ hoàn tiền khớp với yêu cầu.");
        }
    }

    public record SeatCount(long tripId, int booked, int held) {}

    public List<SeatCount> seatCounts(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return db.sql("""
                SELECT trip_id, sum(booked) AS booked, sum(held) AS held FROM (
                    SELECT trip_id, count(*) AS booked, 0 AS held FROM order_seats
                    WHERE trip_id IN (:ids) AND status <> 'CANCELLED' GROUP BY trip_id
                    UNION ALL
                    SELECT trip_id, 0, count(*) FROM trip_seat_holds
                    WHERE trip_id IN (:ids) AND expires_at > statement_timestamp() GROUP BY trip_id
                ) counts GROUP BY trip_id
                """).param("ids", ids).query((row, index) -> new SeatCount(row.getLong("trip_id"),
                        row.getInt("booked"), row.getInt("held"))).list();
    }
}
