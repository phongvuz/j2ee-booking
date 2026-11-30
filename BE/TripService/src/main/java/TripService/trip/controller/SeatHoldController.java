package TripService.trip.controller;

import TripService.trip.service.SeatHoldService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trips/{id}/holds/{seat}")
public class SeatHoldController {
    private final SeatHoldService holds;

    public SeatHoldController(SeatHoldService holds) { this.holds = holds; }

    public record HoldOwner(@NotNull UUID ownerToken) {}
    public record HoldResponse(Instant expiresAt) {}

    @PutMapping
    public HoldResponse hold(@PathVariable @Positive long id, @PathVariable String seat,
            @Valid @RequestBody HoldOwner request) {
        return new HoldResponse(holds.hold(id, seat, request.ownerToken()));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable @Positive long id, @PathVariable String seat,
            @Valid @RequestBody HoldOwner request) {
        holds.release(id, seat, request.ownerToken());
    }
}
