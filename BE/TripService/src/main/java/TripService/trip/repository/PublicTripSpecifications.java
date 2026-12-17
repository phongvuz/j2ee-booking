package TripService.trip.repository;

import TripService.bus.entity.BusStatus;
import TripService.common.exception.InvalidRequestException;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class PublicTripSpecifications {

    private PublicTripSpecifications() {}

    public static Specification<Trip> bookableAt(LocalDateTime now) {
        return (trip, query, cb) -> cb.and(
                cb.equal(trip.get("status"), TripStatus.OPEN),
                cb.isNotNull(trip.get("driverId")), cb.isNotNull(trip.get("endsAt")),
                cb.equal(trip.get("bus").get("status"), BusStatus.ACTIVE),
                cb.or(cb.greaterThan(trip.get("departureDate"), now.toLocalDate()),
                        cb.and(cb.equal(trip.get("departureDate"), now.toLocalDate()),
                                cb.greaterThan(trip.get("departureTime"), now.toLocalTime()))));
    }

    public static Specification<Trip> destinations(List<String> destinations) {
        var names = destinations.stream().map(String::strip).filter(name -> !name.isEmpty())
                .map(name -> name.toLowerCase(Locale.ROOT)).distinct().toList();
        return (trip, query, cb) -> names.isEmpty() ? cb.conjunction() : cb.lower(trip.<String>get("destination")).in(names);
    }

    public static Specification<Trip> timeSlots(List<String> slots) {
        return (trip, query, cb) -> {
            if (slots.isEmpty()) return cb.conjunction();
            Expression<LocalTime> time = trip.get("departureTime");
            List<Predicate> matches = new ArrayList<>();
            for (String slot : slots) {
                matches.add(switch (slot) {
                    case "early" -> cb.lessThan(time, LocalTime.of(6, 0));
                    case "morning" -> cb.and(cb.greaterThanOrEqualTo(time, LocalTime.of(6, 0)),
                            cb.lessThan(time, LocalTime.NOON));
                    case "afternoon" -> cb.and(cb.greaterThanOrEqualTo(time, LocalTime.NOON),
                            cb.lessThan(time, LocalTime.of(18, 0)));
                    case "night" -> cb.greaterThanOrEqualTo(time, LocalTime.of(18, 0));
                    default -> throw new InvalidRequestException("Unknown time slot: " + slot);
                });
            }
            return cb.or(matches.toArray(Predicate[]::new));
        };
    }

    public static Specification<Trip> vehicleTypes(List<String> vehicles) {
        return (trip, query, cb) -> {
            if (vehicles.isEmpty()) return cb.conjunction();
            var type = cb.lower(trip.get("bus").get("type"));
            var limousine = cb.like(type, "%limousine%");
            var sleeper = cb.like(type, "%giường nằm%");
            List<Predicate> matches = new ArrayList<>();
            for (String vehicle : vehicles) {
                matches.add(switch (vehicle) {
                    case "limousine" -> limousine;
                    case "sleeper" -> sleeper;
                    case "other" -> cb.not(cb.or(limousine, sleeper));
                    default -> throw new InvalidRequestException("Unknown vehicle group: " + vehicle);
                });
            }
            return cb.or(matches.toArray(Predicate[]::new));
        };
    }
}
