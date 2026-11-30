package com.nhom.booking.stats;

import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderStatisticsController {
    private final OrderStatisticsService statistics;
    public OrderStatisticsController(OrderStatisticsService statistics) { this.statistics = statistics; }

    @GetMapping("/api/v1/orders/stats")
    public OrderStatisticsService.Stats stats(@RequestParam Instant fromInclusive, @RequestParam Instant toExclusive) {
        return statistics.stats(fromInclusive, toExclusive);
    }
}
