package com.nhom.booking.order.repository;

import com.nhom.booking.order.entity.OrderSeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface OrderSeatRepository extends JpaRepository<OrderSeat, Long> {
    @Query("select count(s) from OrderSeat s where s.tripId = :id and s.status <> CANCELLED")
    int countActiveSeats(@Param("id") long id);

    /** Ghế của vé PENDING hoặc PAID đang chặn bán lại. */
    @Query("select s.seatCode from OrderSeat s where s.tripId = :tripId and s.status <> CANCELLED order by s.seatCode")
    List<String> findSeatCodesByTripId(@Param("tripId") Long tripId);

    /** Trong các ghế được hỏi, ghế nào đã có người đặt trên chuyến này. */
    @Query("select s.seatCode from OrderSeat s where s.tripId = :tripId and s.status <> CANCELLED and s.seatCode in :codes")
    List<String> findTakenSeatCodes(@Param("tripId") Long tripId, @Param("codes") Collection<String> codes);
}
