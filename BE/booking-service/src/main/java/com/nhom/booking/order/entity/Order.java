package com.nhom.booking.order.entity;

import com.nhom.booking.trip.entity.Trip;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Đơn vé. Danh sách ghế nằm ở {@link OrderSeat}. */
@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pnr_code", nullable = false, unique = true, length = 30)
    private String pnrCode;

    @Column(name = "customer_name", nullable = false, length = 150)
    private String customerName;

    @Column(name = "customer_phone", nullable = false, length = 20)
    private String customerPhone;

    @Column(name = "customer_email", length = 254)
    private String customerEmail;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "processed_by", length = 255)
    private String processedBy;

    @Column(name = "total_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalPrice;

    @Column(name = "original_seats")
    private String originalSeats;

    @Column(name = "refund_amount", precision = 12, scale = 2)
    private BigDecimal refundAmount;

    @Column(name = "refund_reference", insertable = false, updatable = false)
    private String refundReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    @Column(name = "paid_at")
    private java.time.Instant paidAt;

    @Column(name = "booking_date", nullable = false)
    private LocalDateTime bookingDate;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    private int paymentRevision;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @BatchSize(size = 50)
    private List<OrderSeat> seats = new ArrayList<>();

    public boolean paymentExpiredAt(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public void refreshStatus() {
        if (seats.stream().anyMatch(seat -> seat.getStatus() == OrderStatus.PENDING)) {
            status = OrderStatus.PENDING;
        } else if (seats.stream().anyMatch(seat -> seat.getStatus() == OrderStatus.PAID)) {
            status = OrderStatus.PAID;
        } else {
            status = OrderStatus.CANCELLED;
        }
    }

    public void ticketsChanged() {
        paymentRevision++;
        refreshStatus();
    }
}
