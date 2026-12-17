package TripService.trip.service;

import TripService.common.dto.PageResponse;
import TripService.common.exception.ResourceNotFoundException;
import TripService.trip.dto.PublicTripResponse;
import TripService.trip.entity.Trip;
import TripService.trip.repository.PublicTripSpecifications;
import TripService.trip.repository.TripRepository;
import TripService.trip.repository.TripSpecifications;
import TripService.trip.repository.TripSalesRepository;
import java.util.ArrayList;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PublicTripService {

    private final TripRepository trips;
    private final Clock clock;
    private final TripSalesRepository sales;

    public PublicTripService(TripRepository trips, Clock clock, TripSalesRepository sales) {
        this.trips = trips;
        this.clock = clock;
        this.sales = sales;
    }

    public PageResponse<PublicTripResponse> search(String from, List<String> destinations, LocalDate date,
            List<String> times, List<String> vehicles, int page, int size) {
        Specification<Trip> filter = bookableNow()
                .and(TripSpecifications.search(from, null, date, null))
                .and(PublicTripSpecifications.destinations(destinations))
                .and(PublicTripSpecifications.timeSlots(times))
                .and(PublicTripSpecifications.vehicleTypes(vehicles));
        var items = new ArrayList<PublicTripResponse>();
        long total = 0;
        long offset = (long) page * size;
        // Lọc tuyến/ngày/xe trong Trip, sau đó hỏi Booking về sức chứa theo lô.
        // Chỉ phân trang kết quả sau khi loại chuyến hết ghế.
        for (int batchNumber = 0; ; batchNumber++) {
            var batch = trips.findAll(filter, PageRequest.of(batchNumber, 200,
                    Sort.by("departureDate", "departureTime", "id")));
            sales.applyCounts(batch.getContent());
            for (Trip trip : batch) {
                if (trip.getAvailableSeats() <= 0) continue;
                if (total >= offset && items.size() < size) items.add(PublicTripResponse.from(trip));
                total++;
            }
            if (!batch.hasNext()) break;
        }
        return new PageResponse<>(items, page, size, total, (int) ((total + size - 1) / size));
    }

    public PublicTripResponse getById(long id) {
        Trip trip = trips.findOne(bookableNow().and((row, query, cb) -> cb.equal(row.get("id"), id)))
                .orElseThrow(() -> new ResourceNotFoundException("chuyến xe", id));
        sales.applyCounts(List.of(trip));
        if (trip.getAvailableSeats() <= 0) throw new ResourceNotFoundException("chuyến xe còn ghế trống", id);
        return PublicTripResponse.from(trip);
    }

    private Specification<Trip> bookableNow() {
        return PublicTripSpecifications.bookableAt(LocalDateTime.now(clock));
    }
}
