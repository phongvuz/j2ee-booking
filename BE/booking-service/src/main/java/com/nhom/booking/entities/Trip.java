package com.nhom.booking.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * TẠM THỜI - bản tối giản để module Order chạy được.
 * Khi người phụ trách Trips/Buses push entity Trip đầy đủ lên develop,
 * hãy XÓA file này và dùng bản của họ (giữ nguyên tên getter dưới đây).
 */
@Entity
@Table(name = "trips")
@Getter
@Setter
@NoArgsConstructor
public class Trip {

    public enum Status { OPEN, CLOSED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_code", nullable = false, length = 20)
    private String tripCode;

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

    @Enumerated(EnumType.STRING)
    private Status status = Status.OPEN;

    public Instant departureAt(ZoneId zone) {
        return LocalDateTime.of(departureDate, departureTime).atZone(zone).toInstant();
    }

    public boolean canBookAt(Instant now, ZoneId zone) {
        return status == Status.OPEN && departureAt(zone).isAfter(now);
    }
}
