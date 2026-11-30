package com.nhom.booking.dtos.order;

import com.nhom.booking.entities.OrderStatus;
import com.nhom.booking.entities.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record TicketDTO(Long id, String seatCode, BigDecimal unitPrice, OrderStatus status,
                        Instant firstSoldAt, Instant lastPaidAt, PaymentMethod paymentMethod,
                        List<Cancellation> cancellations) {

    public record Cancellation(Long id, OrderStatus previousStatus, Instant cancelledAt,
                               Instant previousPaidAt, PaymentMethod previousPaymentMethod,
                               BigDecimal refundAmountVnd, boolean refundDue,
                               Instant refundedAt, PaymentMethod refundMethod, Instant restoredAt) {
    }
}
