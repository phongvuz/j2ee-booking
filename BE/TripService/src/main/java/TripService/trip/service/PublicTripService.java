package TripService.trip.service;

import TripService.common.dto.PageResponse;
import TripService.common.exception.ResourceNotFoundException;
import TripService.trip.dto.PublicTripResponse;
import TripService.trip.entity.Trip;
import TripService.trip.repository.PublicTripSpecifications;
import TripService.trip.repository.TripRepository;
import TripService.trip.repository.TripSpecifications;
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

    public PublicTripService(TripRepository trips, Clock clock) {
        this.trips = trips;
        this.clock = clock;
    }

    public PageResponse<PublicTripResponse> search(String from, String to, LocalDate date,
            List<String> times, List<String> vehicles, int page, int size) {
        Specification<Trip> filter = bookableNow()
                .and(TripSpecifications.search(from, to, date, null))
                .and(PublicTripSpecifications.timeSlots(times))
                .and(PublicTripSpecifications.vehicleTypes(vehicles));
        var pageable = PageRequest.of(page, size, Sort.by("departureDate", "departureTime", "id"));
        return PageResponse.from(trips.findAll(filter, pageable).map(PublicTripResponse::from));
    }

    public PublicTripResponse getById(long id) {
        return trips.findOne(bookableNow().and((trip, query, cb) -> cb.equal(trip.get("id"), id)))
                .map(PublicTripResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", id));
    }

    private Specification<Trip> bookableNow() {
        return PublicTripSpecifications.bookableAt(LocalDateTime.now(clock));
    }
}
