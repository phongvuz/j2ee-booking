package com.nhom.booking.stats;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Orders sở hữu tiền đã thu/hoàn. Dashboard chỉ đọc số liệu qua HTTP. */
@Service
public class OrderStatisticsService {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private final JdbcClient db;

    public OrderStatisticsService(JdbcClient db) { this.db = db; }

    // Giữ một ảnh chụp dữ liệu cho toàn bộ response, kể cả khi có đơn vừa thanh toán.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Stats stats(Instant from, Instant to) {
        if (!to.isAfter(from) || Duration.between(from, to).compareTo(Duration.ofDays(366)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kỳ thống kê phải từ 1 thời điểm đến tối đa 366 ngày.");
        }
        var events = db.sql("""
                WITH events AS (
                    SELECT paid_at AS occurred_at, total_price AS received, 0::numeric AS refunded,
                           COALESCE(array_length(string_to_array(NULLIF(original_seats, ''), ','), 1), 0) AS tickets
                    FROM orders WHERE paid_at IS NOT NULL
                    UNION ALL
                    SELECT refund_confirmed_at, 0, COALESCE(refund_amount, 0), 0
                    FROM orders WHERE refund_confirmed_at IS NOT NULL
                )
                SELECT (occurred_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS day,
                       sum(received) AS received, sum(refunded) AS refunded, sum(tickets) AS tickets
                FROM events WHERE occurred_at >= :from AND occurred_at < :to
                GROUP BY day ORDER BY day
                """).param("from", from.atOffset(ZoneOffset.UTC)).param("to", to.atOffset(ZoneOffset.UTC))
                .query((rs, row) -> new Period(rs.getObject("day", LocalDate.class).toString(),
                        rs.getBigDecimal("received"), rs.getBigDecimal("refunded"), rs.getLong("tickets"))).list();

        Map<String, Period> byDay = new LinkedHashMap<>();
        events.forEach(event -> byDay.put(event.period(), event));
        List<Period> daily = new ArrayList<>();
        Map<YearMonth, Period> monthly = new LinkedHashMap<>();
        LocalDate first = from.atZone(VIETNAM).toLocalDate();
        LocalDate last = to.minusNanos(1).atZone(VIETNAM).toLocalDate();
        Period total = empty("total");
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            Period value = byDay.getOrDefault(day.toString(), empty(day.toString()));
            daily.add(value);
            YearMonth month = YearMonth.from(day);
            monthly.put(month, add(monthly.getOrDefault(month, empty(month.toString())), value));
            total = add(total, value);
        }
        Position position = db.sql("""
                SELECT COALESCE(sum(total_price) FILTER (WHERE status = 'PENDING'), 0) AS amount_due,
                       COALESCE(sum(refund_amount) FILTER
                           (WHERE status = 'CANCELLED' AND refund_reference IS NULL), 0) AS refund_due
                FROM orders
                """).query((rs, row) -> new Position(rs.getBigDecimal("amount_due"), rs.getBigDecimal("refund_due"))).single();
        var recent = db.sql("""
                SELECT o.id, o.pnr_code, o.customer_name, o.trip_id, t.trip_code,
                       o.total_price, o.status, o.booking_date, o.original_seats
                FROM orders o JOIN trips t ON t.id = o.trip_id
                WHERE o.booking_date >= :from AND o.booking_date < :to
                ORDER BY o.booking_date DESC, o.id DESC LIMIT 6
                """).param("from", from.atZone(VIETNAM).toLocalDateTime())
                .param("to", to.atZone(VIETNAM).toLocalDateTime())
                .query((rs, row) -> new RecentOrder(rs.getLong("id"), rs.getString("pnr_code"),
                        rs.getString("customer_name"), rs.getLong("trip_id"), rs.getString("trip_code"),
                        rs.getBigDecimal("total_price"), rs.getString("status"),
                        rs.getTimestamp("booking_date").toLocalDateTime().atZone(VIETNAM).toOffsetDateTime(),
                        rs.getString("original_seats"))).list();
        long users = db.sql("SELECT count(*) FROM users").query(Long.class).single();
        return new Stats(from, to, total.revenueVnd(), total.ticketsSold(), total.receivedVnd(), total.refundedVnd(),
                position.refundDue(), position.amountDue(), users, daily, List.copyOf(monthly.values()), recent);
    }

    private static Period empty(String period) { return new Period(period, ZERO, ZERO, 0); }
    private static Period add(Period left, Period right) {
        return new Period(left.period(), left.receivedVnd().add(right.receivedVnd()),
                left.refundedVnd().add(right.refundedVnd()), left.ticketsSold() + right.ticketsSold());
    }

    public record Period(String period, BigDecimal receivedVnd, BigDecimal refundedVnd, long ticketsSold) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public BigDecimal revenueVnd() { return receivedVnd.subtract(refundedVnd); }
    }
    private record Position(BigDecimal amountDue, BigDecimal refundDue) {}
    public record RecentOrder(long id, String pnrCode, String customerName, long tripId, String tripCode,
            BigDecimal totalPrice, String status, OffsetDateTime bookedAt, String originalSeats) {}
    public record Stats(Instant fromInclusive, Instant toExclusive, BigDecimal revenueVnd, long ticketsSold,
            BigDecimal receivedVnd, BigDecimal refundedVnd, BigDecimal refundDue, BigDecimal amountDue,
            long totalUsers, List<Period> daily, List<Period> monthly, List<RecentOrder> recentOrders) {}
}
