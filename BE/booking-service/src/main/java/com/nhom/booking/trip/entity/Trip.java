package com.nhom.booking.trip.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Booking lưu phần thông tin hành trình để hiển thị vé cũ.
 * Các trường @Transient chỉ có trong dữ liệu hiện tại lấy từ TripService.
 */
@Entity
@Table(name = "trip_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class Trip {

    @Id
    private Long id;

    @Column(name = "trip_code", nullable = false, length = 20)
    private String tripCode;

    @Transient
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

    @Transient
    private int seatCount;

    @Transient
    private Long driverId;

    @Transient
    private java.time.Instant endsAt;

    @Transient
    private Long busId;

    @Transient
    private String busStatus;

    @Transient
    private String seatLayoutVersion;

    public Instant departureAt(ZoneId zone) {
        return departureDate.atTime(departureTime).atZone(zone).toInstant();
    }

    public boolean canBookAt(Instant now, ZoneId zone) {
        return "OPEN".equals(status) && departureAt(zone).isAfter(now);
    }
}
