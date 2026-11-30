package TripService.bus.repository;

import TripService.bus.entity.Bus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusRepository extends JpaRepository<Bus, Long> {

    boolean existsByBusCode(String busCode);
    boolean existsByPlateNumber(String plateNumber);
    boolean existsByBusCodeAndIdNot(String busCode, Long id);
    boolean existsByPlateNumberAndIdNot(String plateNumber, Long id);

    @Query("""
            select b from Bus b where (:status is null or b.status = :status)
            and (:type = '' or lower(b.type) = lower(:type))
            and (lower(b.busCode) like lower(concat('%', :search, '%'))
                 or lower(b.plateNumber) like lower(concat('%', :search, '%')))
            """)
    org.springframework.data.domain.Page<Bus> search(TripService.bus.entity.BusStatus status,
            String type, String search, org.springframework.data.domain.Pageable pageable);

    long countByStatus(TripService.bus.entity.BusStatus status);
    java.util.List<Bus> findTop3ByStatusOrderById(TripService.bus.entity.BusStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bus b where b.id = :id")
    Optional<Bus> findByIdForUpdate(@Param("id") Long id);
}
