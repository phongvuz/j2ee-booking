package TripService.trip.repository;

import TripService.trip.entity.Trip;
import TripService.trip.service.TripSales;
import com.booking.internal.ServiceHttp;
import java.util.HashMap;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/** Đọc dữ liệu bán vé qua API nội bộ, Booking giữ quyền sở hữu dữ liệu. */
@Component
public class TripSalesRepository {
    private final ServiceHttp http;
    private final String url;

    public TripSalesRepository(ServiceHttp http, @Value("${BOOKING_INTERNAL_URL:http://localhost:8081}") String url) {
        this.http = http;
        this.url = url + "/internal/sales";
    }

    public record Ticket(String status, String seats, boolean needsRefundReview) {}
    public record Count(long tripId, int booked, int held) {}
    private record CountsRequest(List<Long> ids) {}
    private record Refund(String reference, String actor) {}

    public TripSales sales(long tripId) {
        return http.request(HttpMethod.GET, url + "/" + tripId, null, TripSales.class);
    }

    public void applyCounts(List<Trip> trips) {
        if (trips.isEmpty()) return;
        var ids = trips.stream().map(Trip::getId).toList();
        var counts = http.request(HttpMethod.POST, url + "/counts", new CountsRequest(ids), Count[].class);
        var byTrip = new HashMap<Long, Count>();
        for (Count count : counts) byTrip.put(count.tripId(), count);
        for (Trip trip : trips) {
            Count count = byTrip.get(trip.getId());
            if (count != null) trip.applySeatCounts(count.booked(), count.held());
        }
    }

    public void releaseHolds(long tripId) {
        http.request(HttpMethod.DELETE, url + "/" + tripId + "/holds", null, Void.class);
    }

    public void confirmRefund(long tripId, long orderId, String reference, String actor) {
        http.request(HttpMethod.PUT, url + "/" + tripId + "/refunds/" + orderId,
                new Refund(reference, actor), Void.class);
    }
}
