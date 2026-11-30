package com.nhom.booking.trip.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Phần dữ liệu chuyến mà Booking cần đọc. TripService sở hữu lịch và phân công;
 * Booking chỉ cập nhật kho ghế sau khi khóa cùng dòng trips trong PostgreSQL.
 */
@Entity
@Table(name = "trips")
@Getter
@Setter
@NoArgsConstructor
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_code", nullable = false, length = 20)
    private String tripCode;

    @Column(nullable = false, insertable = false, updatable = false)
    private String status;

    @Column(nullable = false, length = 100)
    private String departure;

    @Column(nullable = false, length = 100)
    private String destination;

    @Column(name = "departure_date", nullable = false)
    private LocalDate departureDate;

    @Column(name = "departure_time", nullable = false)
    private LocalTime departureTime;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "empty_seats", nullable = false)
    private Integer emptySeats;

    @Column(name = "driver_id", insertable = false, updatable = false)
    private Long driverId;

    @Column(name = "ends_at", insertable = false, updatable = false)
    private java.time.Instant endsAt;

    @Column(name = "bus_id", insertable = false, updatable = false)
    private Long busId;

    public Instant departureAt(ZoneId zone) {
        return departureDate.atTime(departureTime).atZone(zone).toInstant();
    }

    public boolean canBookAt(Instant now, ZoneId zone) {
        return "OPEN".equals(status) && departureAt(zone).isAfter(now);
    }
}
