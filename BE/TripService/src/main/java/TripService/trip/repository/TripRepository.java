package TripService.trip.repository;

import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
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

    long countByDepartureDateAndStatusIn(LocalDate date, List<TripStatus> statuses);

    @Query(value = "SELECT EXISTS(SELECT 1 FROM trips WHERE bus_id = :id AND status IN ('OPEN','DEPARTED'))",
            nativeQuery = true)
    boolean hasScheduledBus(long id);

    @Query(value = "SELECT EXISTS(SELECT 1 FROM trips WHERE driver_id = :id AND status IN ('OPEN','DEPARTED'))",
            nativeQuery = true)
    boolean hasScheduledDriver(long id);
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
