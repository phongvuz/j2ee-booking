package TripService;

import TripService.common.exception.BusinessConflictException;
import TripService.trip.entity.Trip;
import TripService.trip.repository.TripSalesRepository;
import TripService.trip.service.SeatHoldService;
import TripService.trip.service.TripSales;
import com.booking.internal.ServiceHttp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Thay nguồn HTTP bằng fixture cho test MVC. Test tích hợp chạy các nguồn thật. */
@TestConfiguration(proxyBeanMethods = false)
class TripApiFixtures {
    @Bean
    @Primary
    ServiceHttp testServiceHttp() {
        return new ServiceHttp("") {
            @Override
            public <T> T guard(String resourceUrl, Class<T> type) {
                return null;
            }
        };
    }

    @Bean
    @Primary
    TripSalesRepository testSales(JdbcClient db, ServiceHttp http) {
        return new TripSalesRepository(http, "") {
            @Override
            public void applyCounts(List<Trip> trips) {
                for (Trip trip : trips) {
                    int booked = db.sql("SELECT ? - COALESCE(empty_seats, ?) FROM trips WHERE id = ?")
                            .params(trip.getBus().getSeatCount(), trip.getBus().getSeatCount(), trip.getId())
                            .query(Integer.class).single();
                    int held = db.sql("SELECT count(*) FROM trip_seat_holds WHERE trip_id = ? AND expires_at > now()")
                            .param(trip.getId()).query(Integer.class).single();
                    trip.applySeatCounts(booked, held);
                }
            }

            @Override
            public TripSales sales(long id) {
                var tickets = db.sql("""
                        SELECT status, original_seats, refund_amount > 0 AND refund_reference IS NULL AS review
                        FROM orders WHERE trip_id = ?
                        """).param(id).query((row, index) -> new Ticket(row.getString("status"),
                                row.getString("original_seats"), row.getBoolean("review"))).list();
                boolean held = db.sql("SELECT EXISTS(SELECT 1 FROM trip_seat_holds WHERE trip_id = ? AND expires_at > now())")
                        .param(id).query(Boolean.class).single();
                return new TripSales(tickets, held);
            }

            @Override
            public void confirmRefund(long id, long order, String reference, String actor) {
                int accepted = db.sql("""
                        UPDATE orders SET refund_reference = ?
                        WHERE trip_id = ? AND id = ? AND (refund_reference IS NULL OR refund_reference = ?)
                        """).params(reference, id, order, reference).update();
                if (accepted == 0) throw new BusinessConflictException("No matching refund.");
            }
        };
    }

    @Bean
    @Primary
    SeatHoldService testHolds(JdbcClient db, ServiceHttp http) {
        return new SeatHoldService(http, "") {
            @Override
            public Instant hold(long id, String seat, UUID owner) {
                return db.sql("""
                        INSERT INTO trip_seat_holds(trip_id, seat_code, owner_token, expires_at)
                        VALUES (?, ?, ?, now() + interval '5 minutes') RETURNING expires_at
                        """).params(id, seat, owner).query(OffsetDateTime.class).single().toInstant();
            }

            @Override
            public void release(long id, String seat, UUID owner) {
                db.sql("DELETE FROM trip_seat_holds WHERE trip_id = ? AND seat_code = ? AND owner_token = ?")
                        .params(id, seat, owner).update();
            }
        };
    }
}
