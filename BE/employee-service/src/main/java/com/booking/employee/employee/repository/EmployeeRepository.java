package com.booking.employee.employee.repository;

import com.booking.employee.employee.entity.Employee;
import com.booking.employee.employee.entity.EmployeeStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Employee> findOneById(Long id);

    @Query("select e.status as status, count(e) as total from Employee e group by e.status")
    List<StatusCount> countByWorkStatus();

    @Query(value = "SELECT EXISTS(SELECT 1 FROM trips WHERE driver_id = :id AND status IN ('OPEN','DEPARTED'))",
            nativeQuery = true)
    boolean hasScheduledTrips(long id);

    @Query("""
            select e from Employee e where (:status is null or e.status = :status)
            and (:role = '' or lower(e.role) = lower(:role))
            and (:department = '' or lower(e.department) = lower(:department))
            and (lower(e.name) like lower(concat('%', :search, '%'))
                 or lower(e.msnv) like lower(concat('%', :search, '%'))
                 or lower(e.email) like lower(concat('%', :search, '%'))
                 or e.phone like concat('%', :search, '%'))
            """)
    org.springframework.data.domain.Page<Employee> search(EmployeeStatus status, String role, String department,
            String search, org.springframework.data.domain.Pageable pageable);

    List<Employee> findTop3ByStatusOrderById(EmployeeStatus status);

    @Query("select count(e) from Employee e where lower(trim(e.role)) in ('driver', 'tài xế') and e.status <> 'RESIGNED'")
    long countCurrentDrivers();

    interface StatusCount {
        EmployeeStatus getStatus();

        long getTotal();
    }
}
