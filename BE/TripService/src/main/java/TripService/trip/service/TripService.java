package TripService.trip.service;

import TripService.common.dto.PageResponse;
import TripService.trip.dto.TripRequest;
import TripService.trip.dto.TripResponse;
import TripService.trip.entity.TripStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface TripService {

    TripResponse create(TripRequest request);
    TripResponse changeStatus(Long id, TripStatus next);
    void confirmRefund(long id, long orderId, String reference, String actor);
    TripResponse getById(Long id);
    List<String> locations();
    TripTotals totals();
    record TripTotals(long total, long departingToday, long totalBookings, double avgOccupancy) {}
    PageResponse<TripResponse> search(String departure, String destination, LocalDate date,
            Long busId, int page, int size, String keyword);
    PageResponse<AssignedTrip> assignments(long driverId, int page, int size);
    record AssignedTrip(long id, String tripCode, String departure, String destination, LocalDate departureDate,
            LocalTime departureTime, Instant endsAt, String busPlate, TripStatus status) {}
    TripResponse update(Long id, TripRequest request);
    void delete(Long id);
}
