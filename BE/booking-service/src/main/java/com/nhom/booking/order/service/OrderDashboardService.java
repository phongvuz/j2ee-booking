package com.nhom.booking.order.service;

import com.nhom.booking.order.dto.OrderDashboardStats;
import com.nhom.booking.order.dto.OrderDashboardStats.Period;
import com.nhom.booking.order.mapper.OrderMapper;
import com.nhom.booking.order.repository.OrderDashboardRepository;
import com.nhom.booking.order.repository.OrderRepository;
import com.nhom.booking.trip.service.TripClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderDashboardService {

    private final OrderDashboardRepository dashboard;
    private final OrderRepository orders;
    private final AuthClient users;
    private final TripClient trips;
    private final OrderMapper mapper;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrderDashboardStats stats(Instant fromInclusive, Instant toExclusive) {
        if (!fromInclusive.isBefore(toExclusive) || Duration.between(fromInclusive, toExclusive).compareTo(Duration.ofDays(366)) > 0) {
            throw new IllegalArgumentException("Kỳ thống kê phải lớn hơn 0 và tối đa 366 ngày.");
        }
        var rows = new LinkedHashMap<LocalDate, Period>();
        dashboard.daily(fromInclusive, toExclusive).forEach(row -> rows.put(row.getDay(),
                new Period(row.getDay().toString(), row.getReceived(), row.getRefunded(), row.getTicketsSold())));
        var daily = new ArrayList<Period>();
        var monthly = new LinkedHashMap<String, Period>();
        var total = zero("total");
        var first = fromInclusive.atZone(clock.getZone()).toLocalDate();
        var last = toExclusive.minusNanos(1).atZone(clock.getZone()).toLocalDate();
        for (var day = first; !day.isAfter(last); day = day.plusDays(1)) {
            var value = rows.getOrDefault(day, zero(day.toString()));
            daily.add(value);
            var month = YearMonth.from(day).toString();
            monthly.put(month, add(monthly.getOrDefault(month, zero(month)), value));
            total = add(total, value);
        }
        var now = clock.instant();
        var pending = dashboard.pendingByTrip(now);
        var bookable = trips.bookable(pending.stream().map(OrderDashboardRepository.Pending::getTripId).toList(), now);
        var due = pending.stream().filter(row -> bookable.contains(row.getTripId()))
                .map(OrderDashboardRepository.Pending::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var recent = orders.findTop6ByOrderByBookingDateDescIdDesc().stream().map(mapper::toRecentOrder).toList();
        return new OrderDashboardStats(total.revenueVnd(), total.ticketsSold(), total.receivedVnd(), total.refundedVnd(),
                due, dashboard.refundDue(), recent, fromInclusive, toExclusive,
                users.count(), daily, List.copyOf(monthly.values()));
    }

    private static Period zero(String period) {
        return new Period(period, BigDecimal.ZERO, BigDecimal.ZERO, 0);
    }

    private static Period add(Period left, Period right) {
        return new Period(left.period(), left.receivedVnd().add(right.receivedVnd()),
                left.refundedVnd().add(right.refundedVnd()), left.ticketsSold() + right.ticketsSold());
    }
}
