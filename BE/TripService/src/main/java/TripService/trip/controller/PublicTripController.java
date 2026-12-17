package TripService.trip.controller;

import TripService.common.dto.PageResponse;
import TripService.trip.dto.PublicTripResponse;
import TripService.trip.service.PublicTripService;
import TripService.trip.service.SeatHoldService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/trips")
public class PublicTripController {

    private final PublicTripService trips;
    private final SeatHoldService holds;

    public PublicTripController(PublicTripService trips, SeatHoldService holds) {
        this.trips = trips;
        this.holds = holds;
    }

    @GetMapping
    public PageResponse<PublicTripResponse> search(
            @RequestParam(required = false) String from,
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "") List<String> times,
            @RequestParam(defaultValue = "") List<String> vehicles,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return trips.search(from, params.getOrDefault("to", List.of()), date, times, vehicles, page, size);
    }

    @GetMapping("/{id}")
    public PublicTripResponse getById(@PathVariable @Positive long id) {
        return trips.getById(id);
    }

    @GetMapping("/{id}/availability")
    public List<SeatHoldService.SeatState> availability(@PathVariable @Positive long id,
            @RequestParam(required = false) UUID owner) {
        return holds.availability(id, owner);
    }
}
