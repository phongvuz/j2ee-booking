package com.nhom.booking.order.repository;

import com.nhom.booking.order.entity.Order;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface OrderDashboardRepository extends Repository<Order, Long> {

    interface Period {
        LocalDate getDay();
        BigDecimal getReceived();
        BigDecimal getRefunded();
        long getTicketsSold();
    }

    interface Position {
        BigDecimal getAmountDue();
        BigDecimal getRefundDue();
    }

    @Query(value = """
            WITH activity AS (
                SELECT paid_at AS instant, amount / 100.0 AS received, 0 AS refunded, 0 AS tickets
                FROM payment_receipts WHERE status = 'PAID' AND method <> 'DEMO'
                UNION ALL
                SELECT refunded_at, 0, refund_amount / 100.0, 0 FROM ticket_cancellations WHERE refunded_at IS NOT NULL
                UNION ALL
                SELECT first_sold_at, 0, 0, 1 FROM order_seats WHERE first_sold_at IS NOT NULL
                UNION ALL
                SELECT o.paid_at, o.total_price, 0, COALESCE(cardinality(string_to_array(o.original_seats, ',')), 0)
                FROM orders o WHERE o.paid_at IS NOT NULL AND NOT EXISTS (
                    SELECT 1 FROM payment_receipts r WHERE r.order_id = o.id AND r.status = 'PAID'
                )
                UNION ALL
                SELECT refund_confirmed_at, 0, COALESCE(refund_amount, 0), 0
                FROM orders WHERE refund_confirmed_at IS NOT NULL
            )
            SELECT CAST(instant AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date) AS day,
                sum(received) AS received, sum(refunded) AS refunded, sum(tickets) AS "ticketsSold"
            FROM activity WHERE instant >= :fromInclusive AND instant < :toExclusive
            GROUP BY day ORDER BY day
            """, nativeQuery = true)
    List<Period> daily(@Param("fromInclusive") Instant fromInclusive, @Param("toExclusive") Instant toExclusive);

    @Query(value = """
            SELECT
                COALESCE((SELECT SUM(s.unit_price) FROM order_seats s
                    JOIN orders o ON o.id = s.order_id
                    JOIN trips t ON t.id = o.trip_id
                    WHERE s.status = 'PENDING' AND o.expires_at > :now
                      AND t.status = 'OPEN'
                      AND (t.departure_date + t.departure_time) AT TIME ZONE 'Asia/Ho_Chi_Minh' > :now), 0) AS "amountDue",
                COALESCE((SELECT SUM(refund_amount) FROM ticket_cancellations
                    WHERE refund_amount > 0 AND refunded_at IS NULL AND restored_at IS NULL), 0) / 100.0
                + COALESCE((SELECT SUM(o.refund_amount) FROM orders o
                    WHERE o.status = 'CANCELLED' AND o.refund_reference IS NULL
                      AND NOT EXISTS (SELECT 1 FROM order_seats s WHERE s.order_id = o.id)), 0) AS "refundDue"
            """, nativeQuery = true)
    Position position(@Param("now") Instant now);
}
