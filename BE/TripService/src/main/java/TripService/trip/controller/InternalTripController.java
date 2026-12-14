package TripService.trip.controller;

import TripService.common.exception.ResourceNotFoundException;
import TripService.config.TripTimeConfig;
import TripService.trip.entity.TripStatus;
import TripService.trip.repository.TripRepository;
import TripService.trip.service.BookingGuards;
import TripService.trip.service.TripDetails;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal")
public class InternalTripController {
    private final TripRepository trips;
    private final BookingGuards guards;

    public InternalTripController(TripRepository trips, BookingGuards guards) {
        this.trips = trips;
        this.guards = guards;
    }

    @GetMapping("/trips/{id}")
    @Transactional(readOnly = true)
    public TripDetails details(@PathVariable long id) {
        return trips.findById(id).map(TripDetails::from).orElseThrow(() -> new ResourceNotFoundException("chuyến xe", id));
    }

    public record BookableRequest(List<Long> ids, Instant now) {}

    @PostMapping("/trips/bookable")
    @Transactional(readOnly = true)
    public List<Long> bookable(@RequestBody BookableRequest request) {
        return trips.findAllById(request.ids()).stream()
                .filter(trip -> trip.getStatus() == TripStatus.OPEN &&
                        trip.getDepartureDate().atTime(trip.getDepartureTime()).atZone(TripTimeConfig.VIETNAM)
                                .toInstant().isAfter(request.now()))
                .map(trip -> trip.getId()).toList();
    }

    @PutMapping("/trips/{id}/guard/{token}")
    public TripDetails acquire(@PathVariable long id, @PathVariable UUID token) {
        return guards.acquire(id, token);
    }

    @DeleteMapping("/trips/{id}/guard/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable long id, @PathVariable UUID token) {
        guards.release(id, token);
    }

    @GetMapping("/drivers/{id}/assigned")
    public boolean assigned(@PathVariable long id) {
        return trips.hasScheduledDriver(id);
    }
}
