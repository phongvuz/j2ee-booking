package TripService.trip.dto;

import TripService.bus.dto.BusResponse;
import TripService.trip.entity.TripStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record TripResponse(Long id, String tripCode, BusResponse bus, String departure, String destination,
        LocalDate departureDate, LocalTime departureTime, BigDecimal price, int emptySeats, TripStatus status,
        Long driverId, java.time.Instant endsAt) {
}
