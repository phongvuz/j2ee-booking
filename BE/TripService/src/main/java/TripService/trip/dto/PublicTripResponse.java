package TripService.trip.dto;

import TripService.bus.entity.Bus;
import TripService.config.TripTimeConfig;
import TripService.trip.entity.Trip;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PublicTripResponse(long tripId, String tripCode, String departure, String destination,
        OffsetDateTime departsAt, BigDecimal priceVnd, int availableSeats, PublicBus bus) {

    public record PublicBus(long busId, String type, int seatCount, String seatLayoutVersion) {}

    public static PublicTripResponse from(Trip trip) {
        Bus bus = trip.getBus();
        var departure = trip.getDepartureDate().atTime(trip.getDepartureTime()).atZone(TripTimeConfig.VIETNAM);
        var publicBus = new PublicBus(bus.getId(), bus.getType(), bus.getSeatCount(), bus.getSeatLayoutVersion());
        return new PublicTripResponse(trip.getId(), trip.getTripCode(), trip.getDeparture(), trip.getDestination(),
                departure.toOffsetDateTime(), trip.getPrice(), trip.getAvailableSeats(), publicBus);
    }
}
