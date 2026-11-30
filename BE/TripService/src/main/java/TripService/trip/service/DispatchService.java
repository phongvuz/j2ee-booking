package TripService.trip.service;

import TripService.common.exception.BusinessConflictException;
import TripService.common.exception.InvalidRequestException;
import TripService.config.TripTimeConfig;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class DispatchService {
    private final JdbcClient db;

    public DispatchService(JdbcClient db) {
        this.db = db;
    }

    // Hai khoảng [start, end) tiếp giáp nhau được dùng chung xe và tài xế.
    private static final String CONFLICT = """
            t.status IN ('OPEN','DEPARTED') AND t.id <> :excluded
            AND ((:departing AND t.status = 'DEPARTED') OR
                 ((t.departure_date + t.departure_time) AT TIME ZONE 'Asia/Ho_Chi_Minh' < :finish
                  AND (t.ends_at IS NULL OR t.ends_at > :start)))
            """;

    public void validate(Trip trip, TripStatus next) {
        var start = trip.getDepartureDate().atTime(trip.getDepartureTime())
                .atZone(TripTimeConfig.VIETNAM).toInstant();
        var finish = trip.getEndsAt();
        if (finish != null && !finish.isAfter(start)) {
            throw new InvalidRequestException("Giờ kết thúc phải sau giờ xuất bến.");
        }
        if (next != TripStatus.OPEN && next != TripStatus.DEPARTED) return;
        if (trip.getDriverId() == null || finish == null) {
            throw new BusinessConflictException("Cần tài xế và giờ kết thúc để mở bán hoặc xuất bến.");
        }
        // Xe rồi đến nhân viên. B4 khóa cùng dòng trước khi thay đổi trạng thái.
        String bus = db.sql("SELECT status FROM buses WHERE id = ? FOR UPDATE")
                .param(trip.getBus().getId()).query(String.class).single();
        if (!"ACTIVE".equals(bus)) throw new BusinessConflictException("Xe chưa sẵn sàng.");
        boolean eligible = db.sql("""
                SELECT status = 'WORKING' AND lower(trim(role)) IN ('driver','tài xế')
                FROM employees WHERE id = ? FOR UPDATE
                """).param(trip.getDriverId()).query(Boolean.class).optional().orElse(false);
        if (!eligible) throw new BusinessConflictException("Tài xế không đủ điều kiện lái.");

        var conflict = db.sql("SELECT t.trip_code FROM trips t WHERE (t.bus_id = :bus OR t.driver_id = :driver) AND "
                + CONFLICT + " ORDER BY t.id LIMIT 1")
                .param("bus", trip.getBus().getId()).param("driver", trip.getDriverId())
                .param("excluded", trip.getId() == null ? 0L : trip.getId())
                .param("departing", next == TripStatus.DEPARTED)
                .param("start", start.atOffset(ZoneOffset.UTC))
                .param("finish", finish.atOffset(ZoneOffset.UTC)).query(String.class).optional();
        if (conflict.isPresent()) throw new BusinessConflictException("Xe hoặc tài xế đang bận ở chuyến " + conflict.get());
    }

    public record Driver(long driverId, String msnv, String name, boolean available, String reason) {}

    public List<Driver> drivers(OffsetDateTime start, OffsetDateTime finish, long excluded, boolean departing) {
        if (!finish.isAfter(start)) throw new InvalidRequestException("Giờ kết thúc phải sau giờ xuất bến.");
        return db.sql("""
                SELECT e.id, e.emp_code, e.name, e.status,
                       (SELECT t.trip_code FROM trips t WHERE t.driver_id = e.id AND
                """ + CONFLICT + """
                        ORDER BY t.id LIMIT 1) AS busy_trip
                FROM employees e WHERE lower(trim(e.role)) IN ('driver','tài xế') ORDER BY e.name, e.id
                """).param("start", start).param("finish", finish).param("excluded", excluded).param("departing", departing)
                .query((rs, row) -> {
                    String reason = switch (rs.getString("status")) {
                        case "ON_LEAVE" -> "Đang nghỉ phép";
                        case "RESIGNED" -> "Đã nghỉ việc";
                        default -> rs.getString("busy_trip") == null ? null : "Bận chuyến " + rs.getString("busy_trip");
                    };
                    return new Driver(rs.getLong("id"), rs.getString("emp_code"), rs.getString("name"), reason == null, reason);
                }).list();
    }
}
