package TripService.trip.service;

import TripService.bus.entity.BusStatus;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record TripDetails(long id, String tripCode, String departure, String destination,
        LocalDate departureDate, LocalTime departureTime, BigDecimal price, TripStatus status,
        Long driverId, Instant endsAt, long busId, BusStatus busStatus, int seatCount, String seatLayoutVersion) {

    public static TripDetails from(Trip trip) {
        var bus = trip.getBus();
        return new TripDetails(trip.getId(), trip.getTripCode(), trip.getDeparture(), trip.getDestination(),
                trip.getDepartureDate(), trip.getDepartureTime(), trip.getPrice(), trip.getStatus(),
                trip.getDriverId(), trip.getEndsAt(), bus.getId(), bus.getStatus(), bus.getSeatCount(), bus.getSeatLayoutVersion());
    }
}
