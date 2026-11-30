package com.nhom.booking.services.order;

import com.nhom.booking.dtos.order.OrderDashboardStats;
import com.nhom.booking.mappers.OrderMapper;
import com.nhom.booking.repositories.OrderDashboardRepository;
import com.nhom.booking.repositories.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class OrderDashboardService {

    private final OrderDashboardRepository dashboard;
    private final OrderRepository orders;
    private final OrderMapper mapper;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderDashboardStats stats(Instant fromInclusive, Instant toExclusive) {
        if (!fromInclusive.isBefore(toExclusive)) {
            throw new IllegalArgumentException("fromInclusive phải trước toExclusive.");
        }
        var totals = dashboard.totals(fromInclusive, toExclusive, clock.instant());
        var recent = orders.findTop6ByOrderByBookingDateDescIdDesc().stream().map(mapper::toRecentOrder).toList();
        return new OrderDashboardStats(totals.getReceived().subtract(totals.getRefunded()), totals.getTicketsSold(),
                totals.getReceived(), totals.getRefunded(), totals.getAmountDue(), totals.getRefundDue(), recent);
    }
}
