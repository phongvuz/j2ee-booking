package TripService.trip.entity;

import TripService.bus.entity.Bus;
import TripService.common.exception.BusinessConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import jakarta.persistence.Transient;

@Entity
@Table(name = "trips")
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_code", nullable = false, unique = true, length = 20)
    private String tripCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bus_id", nullable = false)
    private Bus bus;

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
    private int bookedSeats;

    @Transient
    private int heldSeats;

    @Column(name = "driver_id")
    private Long driverId;

    @Column(name = "ends_at")
    private java.time.Instant endsAt;

    public void assign(Long driverId, java.time.Instant endsAt) {
        this.driverId = driverId;
        this.endsAt = endsAt;
    }

    public Long getDriverId() { return driverId; }
    public java.time.Instant getEndsAt() { return endsAt; }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TripStatus status = TripStatus.DRAFT;

    public void changeStatus(TripStatus next) {
        requireTransition(next);
        status = next;
    }

    public void requireTransition(TripStatus next) {
        if (!status.allows(next)) {
            throw new BusinessConflictException(
                    "Không thể chuyển trạng thái chuyến từ " + status + " sang " + next + ".");
        }
    }

    public TripStatus getStatus() { return status; }

    protected Trip() {
    }

    public Trip(String tripCode, Bus bus, String departure, String destination, LocalDate departureDate,
            LocalTime departureTime, BigDecimal price) {
        updateDetails(tripCode, bus, departure, destination, departureDate, departureTime, price);
    }

    public void updateDetails(String tripCode, Bus bus, String departure, String destination,
            LocalDate departureDate, LocalTime departureTime, BigDecimal price) {
        this.tripCode = tripCode;
        this.bus = bus;
        this.departure = departure;
        this.destination = destination;
        this.departureDate = departureDate;
        this.departureTime = departureTime;
        this.price = price;
    }

    public Long getId() { return id; }
    public String getTripCode() { return tripCode; }
    public Bus getBus() { return bus; }
    public String getDeparture() { return departure; }
    public String getDestination() { return destination; }
    public LocalDate getDepartureDate() { return departureDate; }
    public LocalTime getDepartureTime() { return departureTime; }
    public BigDecimal getPrice() { return price; }
    public void applySeatCounts(int booked, int held) {
        this.bookedSeats = booked;
        this.heldSeats = held;
    }

    public int getEmptySeats() { return Math.max(0, bus.getSeatCount() - bookedSeats); }
    public int getAvailableSeats() { return Math.max(0, getEmptySeats() - heldSeats); }
}
