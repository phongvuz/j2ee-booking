package com.nhom.booking.order.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.nhom.booking.order.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/** Số tiền trả về tính bằng VND. */
public record OrderDashboardStats(BigDecimal revenueVnd, long ticketsSold, BigDecimal received,
                                  BigDecimal refunded, BigDecimal amountDue, BigDecimal refundDue,
                                  List<RecentOrder> recentOrders, Instant fromInclusive, Instant toExclusive,
                                  long totalUsers, List<Period> daily, List<Period> monthly) {
    @JsonProperty
    public BigDecimal receivedVnd() { return received; }

    @JsonProperty
    public BigDecimal refundedVnd() { return refunded; }

    public record Period(String period, BigDecimal receivedVnd, BigDecimal refundedVnd, long ticketsSold) {
        @JsonProperty
        public BigDecimal revenueVnd() { return receivedVnd.subtract(refundedVnd); }
    }

    public record RecentOrder(Long id, String pnrCode, Long tripId, String customerName,
                              OrderStatus status, BigDecimal totalPrice, LocalDateTime bookingDate,
                              int seatCount) {
    }
}
