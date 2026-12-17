package com.nhom.booking.order.entity;

import com.nhom.booking.payment.entity.PaymentMethod;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ticket_cancellations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketCancellation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id")
    private OrderSeat ticket;

    @Enumerated(EnumType.STRING)
    private OrderStatus previousStatus;

    private Instant previousPaidAt;

    @Enumerated(EnumType.STRING)
    private PaymentMethod previousPaymentMethod;

    private Instant cancelledAt;
    private String cancelledBy;
    private long refundAmount;
    private Instant refundedAt;

    @Enumerated(EnumType.STRING)
    private PaymentMethod refundMethod;

    private String refundedBy;
    private Instant restoredAt;
    private String restoredBy;

    public TicketCancellation(OrderSeat ticket, Instant now, String staffSubject) {
        this.ticket = ticket;
        this.previousStatus = ticket.getStatus();
        this.previousPaidAt = ticket.getLastPaidAt();
        this.previousPaymentMethod = ticket.getPaymentMethod();
        this.cancelledAt = now;
        this.cancelledBy = staffSubject;
        if (previousStatus == OrderStatus.PAID && ticket.getPaymentMethod() != PaymentMethod.DEMO) {
            this.refundAmount = ticket.getUnitPrice().movePointRight(2).longValueExact();
        }
    }

    public BigDecimal getRefundAmountVnd() {
        return BigDecimal.valueOf(refundAmount, 2);
    }

    public boolean isRefundDue() {
        return refundAmount > 0 && refundedAt == null && restoredAt == null;
    }

    public void confirmRefund(PaymentMethod method, Instant now, String staffSubject) {
        refundedAt = now;
        refundMethod = method;
        refundedBy = staffSubject;
    }

    public void restore(Instant now, String staffSubject) {
        restoredAt = now;
        restoredBy = staffSubject;
    }
}
