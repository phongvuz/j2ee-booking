package com.nhom.booking.order.entity;

import com.nhom.booking.payment.entity.PaymentMethod;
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
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Một vé ứng với một ghế trong đơn. Vé đã hủy vẫn giữ lịch sử. */
@Entity
@Table(name = "order_seats")
@Getter
@Setter
@NoArgsConstructor
public class OrderSeat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "trip_id", nullable = false)
    private Long tripId;

    @Column(name = "seat_code", nullable = false, length = 10)
    private String seatCode;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.PENDING;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    private Instant firstSoldAt;
    private Instant lastPaidAt;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL)
    @OrderBy("id ASC")
    @BatchSize(size = 50)
    private List<TicketCancellation> cancellations = new ArrayList<>();

    public TicketCancellation latestCancellation() {
        return cancellations.isEmpty() ? null : cancellations.get(cancellations.size() - 1);
    }

    public void cancel(Instant now, String staffSubject) {
        cancellations.add(new TicketCancellation(this, now, staffSubject));
        status = OrderStatus.CANCELLED;
    }

    public void markPaid(PaymentMethod method, Instant paidAt) {
        status = OrderStatus.PAID;
        paymentMethod = method;
        lastPaidAt = paidAt;
        if (firstSoldAt == null && method != PaymentMethod.DEMO) {
            firstSoldAt = paidAt;
        }
    }
}
