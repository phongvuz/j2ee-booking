package com.nhom.booking.trip.repository;

import com.nhom.booking.trip.entity.Trip;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Khóa cùng dòng trips mà TripService dùng để sửa lịch và thay đổi trạng thái.
 * Hai ứng dụng có repository riêng nhưng cùng database/schema PostgreSQL.
 */
public interface TripRepository extends JpaRepository<Trip, Long> {

    /** Khóa dòng chuyến để các lần đặt/hủy vé cùng lúc được xử lý lần lượt. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);
}
