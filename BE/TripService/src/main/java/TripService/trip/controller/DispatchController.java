package TripService.trip.controller;

import TripService.trip.service.DispatchService;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DispatchController {
    private final DispatchService dispatch;

    public DispatchController(DispatchService dispatch) {
        this.dispatch = dispatch;
    }

    @GetMapping("/api/trips/drivers")
    public List<DispatchService.Driver> drivers(@RequestParam OffsetDateTime startsAt,
            @RequestParam OffsetDateTime endsAt, @RequestParam(defaultValue = "0") long excludeTripId,
            @RequestParam(defaultValue = "false") boolean departing) {
        return dispatch.drivers(startsAt, endsAt, excludeTripId, departing);
    }
}
