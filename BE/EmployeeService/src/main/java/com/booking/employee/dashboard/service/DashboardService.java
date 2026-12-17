package com.booking.employee.dashboard.service;

import com.booking.employee.employee.service.EmployeeService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DashboardService {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private final EmployeeService employees;
    private final DashboardSources sources;

    DashboardService(EmployeeService employees, DashboardSources sources) {
        this.employees = employees;
        this.sources = sources;
    }

    public Stats stats(LocalDate from, LocalDate to, String token) {
        if (from == null && to == null) {
            from = LocalDate.now(VIETNAM);
            to = from;
        }
        if (from == null || to == null || to.isBefore(from) || LocalDate.MAX.equals(to)
                || ChronoUnit.DAYS.between(from, to) >= 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cần cả from và to; kỳ thống kê tối đa 366 ngày và from không sau to.");
        }
        var orders = sources.orders(from.atStartOfDay(VIETNAM).toInstant(),
                to.plusDays(1).atStartOfDay(VIETNAM).toInstant(), token);
        var buses = sources.buses(token);
        EmployeeService.Headcount headcount;
        List<String> onLeaveNames;
        try {
            headcount = employees.headcount();
            onLeaveNames = employees.onLeaveNames();
        } catch (DataAccessException failure) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Không lấy được số liệu nhân sự.", failure);
        }
        List<Alert> alerts = new ArrayList<>();
        if (buses.maintenanceBuses().signum() > 0) {
            alerts.add(new Alert("alert-maintenance", "warning", buses.maintenanceBuses() + " xe đang bảo dưỡng",
                    "Bao gồm: " + String.join(", ", buses.maintenancePlates()), "Khi tải dữ liệu"));
        }
        if (headcount.onLeave() > 0) {
            alerts.add(new Alert("alert-leave", "info", headcount.onLeave() + " nhân sự đang nghỉ phép",
                    "Bao gồm: " + String.join(", ", onLeaveNames), "Khi tải dữ liệu"));
        }
        return new Stats(from, to, orders.revenueVnd(), orders.ticketsSold().longValueExact(),
                buses.activeBuses().longValueExact(), headcount, buses, orders.receivedVnd(), orders.refundedVnd(),
                orders.refundDue(), orders.amountDue(), orders.totalUsers().longValueExact(),
                orders.daily(), orders.monthly(), orders.recentOrders(), alerts);
    }

    public record Stats(LocalDate from, LocalDate to, BigDecimal revenueVnd, long ticketsSold, long activeBuses,
                 EmployeeService.Headcount employees, DashboardSources.BusesResponse buses,
                 BigDecimal receivedVnd, BigDecimal refundedVnd, BigDecimal refundDue, BigDecimal amountDue,
                 long totalUsers, List<DashboardSources.Period> daily, List<DashboardSources.Period> monthly,
                 List<DashboardSources.RecentOrder> recentOrders, List<Alert> systemAlerts) {
        @com.fasterxml.jackson.annotation.JsonProperty
        public BigDecimal received() { return receivedVnd; }

        @com.fasterxml.jackson.annotation.JsonProperty
        public BigDecimal refunded() { return refundedVnd; }
    }

    record Alert(String id, String type, String title, String message, String time) {}
}
