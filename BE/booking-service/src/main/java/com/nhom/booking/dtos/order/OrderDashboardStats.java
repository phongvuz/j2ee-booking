package com.nhom.booking.dtos.order;

import com.nhom.booking.entities.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Số tiền trả về tính bằng VND. */
public record OrderDashboardStats(BigDecimal revenueVnd, long ticketsSold, BigDecimal received,
                                  BigDecimal refunded, BigDecimal amountDue, BigDecimal refundDue,
                                  List<RecentOrder> recentOrders) {

    public record RecentOrder(Long id, String pnrCode, Long tripId, String customerName,
                              OrderStatus status, BigDecimal totalPrice, LocalDateTime bookingDate,
                              int seatCount) {
    }
}
