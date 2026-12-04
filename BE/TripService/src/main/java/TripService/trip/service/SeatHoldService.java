package TripService.trip.service;

import com.booking.internal.ServiceHttp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

/** Giữ nguyên API chọn ghế của Trip; Booking ghi giữ ghế và vé trong cùng database. */
@Service
public class SeatHoldService {
    private final ServiceHttp http;
    private final String url;

    public SeatHoldService(ServiceHttp http, @Value("${BOOKING_INTERNAL_URL:http://localhost:8081}") String url) {
        this.http = http;
        this.url = url + "/internal/sales";
    }

    private record Owner(UUID ownerToken) {}
    public record SeatState(String seat, boolean booked, boolean mine) {}

    public Instant hold(long id, String seat, UUID owner) {
        return http.request(HttpMethod.PUT, holdUrl(id, seat), new Owner(owner), Instant.class);
    }

    public void release(long id, String seat, UUID owner) {
        http.request(HttpMethod.DELETE, holdUrl(id, seat), new Owner(owner), Void.class);
    }

    private String holdUrl(long id, String seat) {
        return UriComponentsBuilder.fromUriString(url).pathSegment(Long.toString(id), "holds", seat)
                .build().encode().toUriString();
    }

    public List<SeatState> availability(long tripId, UUID owner) {
        String endpoint = url + "/" + tripId + "/availability";
        if (owner != null) endpoint += "?owner=" + owner;
        return Arrays.asList(http.request(HttpMethod.GET, endpoint, null, SeatState[].class));
    }
}
