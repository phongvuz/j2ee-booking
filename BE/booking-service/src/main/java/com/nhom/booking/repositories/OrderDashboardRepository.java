package com.nhom.booking.repositories;

import com.nhom.booking.entities.Order;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;

public interface OrderDashboardRepository extends Repository<Order, Long> {

    interface Totals {
        BigDecimal getReceived();
        BigDecimal getRefunded();
        long getTicketsSold();
        BigDecimal getAmountDue();
        BigDecimal getRefundDue();
    }

    @Query(value = """
            SELECT
                COALESCE((SELECT SUM(amount) FROM payment_receipts
                    WHERE status = 'PAID' AND method <> 'DEMO'
                      AND paid_at >= :fromInclusive AND paid_at < :toExclusive), 0) / 100.0 AS "received",
                COALESCE((SELECT SUM(refund_amount) FROM ticket_cancellations
                    WHERE refunded_at >= :fromInclusive AND refunded_at < :toExclusive), 0) / 100.0 AS "refunded",
                (SELECT COUNT(*) FROM order_seats
                    WHERE first_sold_at >= :fromInclusive AND first_sold_at < :toExclusive) AS "ticketsSold",
                COALESCE((SELECT SUM(s.unit_price) FROM order_seats s
                    JOIN orders o ON o.id = s.order_id
                    JOIN trips t ON t.id = o.trip_id
                    WHERE s.status = 'PENDING' AND o.expires_at > :now
                      AND t.status = 'OPEN'
                      AND (t.departure_date + t.departure_time) AT TIME ZONE 'Asia/Ho_Chi_Minh' > :now), 0) AS "amountDue",
                COALESCE((SELECT SUM(refund_amount) FROM ticket_cancellations
                    WHERE refund_amount > 0 AND refunded_at IS NULL AND restored_at IS NULL), 0) / 100.0 AS "refundDue"
            """, nativeQuery = true)
    Totals totals(@Param("fromInclusive") Instant fromInclusive, @Param("toExclusive") Instant toExclusive,
                  @Param("now") Instant now);
}
