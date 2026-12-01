package TripService.trip.repository;

import TripService.trip.entity.Trip;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TripRepository extends JpaRepository<Trip, Long>, JpaSpecificationExecutor<Trip> {

    boolean existsByTripCode(String tripCode);
    boolean existsByTripCodeAndIdNot(String tripCode, Long id);
    boolean existsByBusId(Long busId);

    @Query(value = "SELECT departure AS location FROM trips UNION SELECT destination FROM trips ORDER BY location", nativeQuery = true)
    List<String> locations();

    interface Totals {
        long getTotal();
        long getDepartingToday();
        long getTotalBookings();
        double getAvgOccupancy();
    }

    @Query(value = """
            SELECT count(*) AS total,
              count(*) FILTER (WHERE t.departure_date = :today AND t.status IN ('OPEN','DEPARTED')) AS "departingToday",
              coalesce(sum(b.seat_count - t.empty_seats), 0) AS "totalBookings",
              coalesce(avg((b.seat_count - t.empty_seats) * 100.0 / b.seat_count), 0) AS "avgOccupancy"
            FROM trips t JOIN buses b ON b.id = t.bus_id
            """, nativeQuery = true)
    Totals totals(@Param("today") LocalDate today);

    @Query(value = "SELECT EXISTS(SELECT 1 FROM trips WHERE bus_id = :id AND status IN ('OPEN','DEPARTED'))",
            nativeQuery = true)
    boolean hasScheduledBus(long id);
    boolean existsByBusIdAndDepartureDateAndDepartureTime(Long busId, LocalDate date, LocalTime time);
    boolean existsByBusIdAndDepartureDateAndDepartureTimeAndIdNot(
            Long busId, LocalDate date, LocalTime time, Long id);

    @Override
    @EntityGraph(attributePaths = "bus")
    Page<Trip> findAll(Specification<Trip> specification, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);
}
