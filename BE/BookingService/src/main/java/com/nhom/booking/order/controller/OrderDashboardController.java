package com.nhom.booking.order.controller;

import com.nhom.booking.order.dto.OrderDashboardStats;
import com.nhom.booking.order.service.OrderDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequiredArgsConstructor
public class OrderDashboardController {

    private final OrderDashboardService dashboard;

    @GetMapping("/api/v1/orders/stats")
    public OrderDashboardStats stats(@RequestParam Instant fromInclusive, @RequestParam Instant toExclusive) {
        return dashboard.stats(fromInclusive, toExclusive);
    }
}
