package com.nhom.booking.payment.repository;

import com.nhom.booking.payment.entity.TicketEmail;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface TicketEmailRepository extends JpaRepository<TicketEmail, Long> {

    @Query("select e.orderId from TicketEmail e where e.status in :statuses and e.nextAttemptAt <= :now order by e.nextAttemptAt")
    List<Long> findDueIds(@Param("statuses") Set<TicketEmail.Status> statuses,
                          @Param("now") Instant now, Pageable page);

    @Query("""
            select e.orderId from TicketEmail e where e.status in :statuses and e.nextAttemptAt <= :now
            and (e.kafkaRetryAt is null or e.kafkaRetryAt <= :now) order by e.nextAttemptAt, e.orderId
            """)
    List<Long> findDueKafkaIds(Set<TicketEmail.Status> statuses, Instant now, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from TicketEmail e where e.orderId = :id")
    Optional<TicketEmail> findForUpdate(@Param("id") Long id);
}
