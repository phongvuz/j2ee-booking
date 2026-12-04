package TripService.trip.service;

import TripService.common.exception.BusinessConflictException;
import TripService.common.exception.InvalidRequestException;
import TripService.config.TripTimeConfig;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import com.booking.internal.ServiceHttp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class DispatchService {
    private final JdbcClient db;

    private final ServiceHttp http;
    private final String employeesUrl;

    public DispatchService(JdbcClient db, ServiceHttp http,
            @Value("${EMPLOYEE_INTERNAL_URL:http://localhost:8082}") String employeesUrl) {
        this.db = db;
        this.http = http;
        this.employeesUrl = employeesUrl;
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
        // Giữ khóa xe tại Trip và khóa hồ sơ tài xế tại Employee.
        String bus = db.sql("SELECT status FROM buses WHERE id = ? FOR UPDATE")
                .param(trip.getBus().getId()).query(String.class).single();
        if (!"ACTIVE".equals(bus)) throw new BusinessConflictException("Xe chưa sẵn sàng.");
        try {
            http.guard(employeesUrl + "/internal/drivers/" + trip.getDriverId() + "/guard", Void.class);
        } catch (ResponseStatusException failure) {
            if (failure.getStatusCode().value() == 404) {
                throw new BusinessConflictException("Tài xế không đủ điều kiện lái.");
            }
            throw failure;
        }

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
        DriverProfile[] profiles = http.request(HttpMethod.GET, employeesUrl + "/internal/drivers", null, DriverProfile[].class);
        Map<Long, String> busy = new java.util.HashMap<>();
        db.sql("SELECT DISTINCT ON (t.driver_id) t.driver_id, t.trip_code FROM trips t WHERE "
                + CONFLICT + " ORDER BY t.driver_id, t.id")
                .param("start", start).param("finish", finish).param("excluded", excluded).param("departing", departing)
                .query((row, index) -> {
                    busy.put(row.getLong("driver_id"), row.getString("trip_code"));
                    return row.getLong("driver_id");
                }).list();
        return java.util.Arrays.stream(profiles).map(profile -> {
            String busyTrip = busy.get(profile.id());
            String reason = switch (profile.status()) {
                case "ON_LEAVE" -> "Đang nghỉ phép";
                case "RESIGNED" -> "Đã nghỉ việc";
                default -> busyTrip == null ? null : "Bận chuyến " + busyTrip;
            };
            return new Driver(profile.id(), profile.msnv(), profile.name(), reason == null, reason);
        }).toList();
    }

    private record DriverProfile(long id, String msnv, String name, String status) {}
}
