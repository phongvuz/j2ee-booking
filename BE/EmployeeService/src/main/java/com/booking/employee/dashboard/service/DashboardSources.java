package com.booking.employee.dashboard.service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@Component
class DashboardSources {

    private final RestClient client;
    private final String ordersUrl;
    private final String busesUrl;
    private final LoadBalancerClient loadBalancer;

    DashboardSources(@Value("${dashboard.orders-stats-url}") String ordersUrl,
                     @Value("${dashboard.buses-stats-url}") String busesUrl,
                     LoadBalancerClient loadBalancer) {
        this.ordersUrl = ordersUrl;
        this.busesUrl = busesUrl;
        this.loadBalancer = loadBalancer;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().requestFactory(factory).build();
    }

    OrdersResponse orders(Instant from, Instant to, String token) {
        var data = read("Orders", sourceUrl("Orders", ordersUrl, "booking-service", "/api/v1/orders/stats"),
                Map.of("fromInclusive", from, "toExclusive", to), token,
                OrdersResponse.class);
        if (data.revenueVnd() == null || data.receivedVnd() == null || data.refundedVnd() == null
                || data.amountDue() == null || data.refundDue() == null || data.daily() == null
                || data.monthly() == null || data.recentOrders() == null) {
            throw unavailable("Orders");
        }
        count(data.ticketsSold(), "Orders");
        count(data.totalUsers(), "Orders");
        if (data.receivedVnd().signum() < 0 || data.refundedVnd().signum() < 0
                || data.amountDue().signum() < 0 || data.refundDue().signum() < 0
                || data.receivedVnd().subtract(data.refundedVnd()).compareTo(data.revenueVnd()) != 0) {
            throw unavailable("Orders");
        }
        validatePeriods(data.daily());
        validatePeriods(data.monthly());
        return data;
    }

    private void validatePeriods(List<Period> periods) {
        for (Period period : periods) {
            if (period == null || period.period() == null || period.period().isBlank()
                    || period.receivedVnd() == null || period.refundedVnd() == null || period.revenueVnd() == null
                    || period.ticketsSold() == null || period.ticketsSold() < 0
                    || period.receivedVnd().signum() < 0 || period.refundedVnd().signum() < 0
                    || period.receivedVnd().subtract(period.refundedVnd()).compareTo(period.revenueVnd()) != 0) {
                throw unavailable("Orders");
            }
        }
    }

    BusesResponse buses(String token) {
        var data = read("Buses", sourceUrl("Buses", busesUrl, "trip-service", "/api/buses/stats"),
                Map.of(), token, BusesResponse.class);
        count(data.activeBuses(), "Buses");
        count(data.maintenanceBuses(), "Buses");
        count(data.inactiveBuses(), "Buses");
        count(data.totalTrips(), "Buses");
        if (data.maintenancePlates() == null) throw unavailable("Buses");
        return data;
    }

    private String sourceUrl(String source, String configuredUrl, String serviceId, String path) {
        // URL tường minh dùng khi chạy riêng/test. Nếu bỏ trống, tìm địa chỉ qua Eureka.
        if (!configuredUrl.isBlank()) return configuredUrl;
        var instance = loadBalancer.choose(serviceId);
        if (instance == null) throw unavailable(source);
        return instance.getUri().resolve(path).toString();
    }

    private <T> T read(String source, String url, Map<String, ?> params, String token, Class<T> type) {
        try {
            URI endpoint = URI.create(url.strip());
            if (!("http".equalsIgnoreCase(endpoint.getScheme()) || "https".equalsIgnoreCase(endpoint.getScheme()))
                    || endpoint.getHost() == null || endpoint.getRawUserInfo() != null
                    || endpoint.getRawQuery() != null || endpoint.getRawFragment() != null) {
                throw unavailable(source);
            }
            var uri = UriComponentsBuilder.fromUri(endpoint);
            params.forEach((name, value) -> uri.queryParam(name, UriUtils.encode(value.toString(), StandardCharsets.UTF_8)));
            var response = client.get().uri(uri.build(true).toUri()).accept(MediaType.APPLICATION_JSON)
                    .headers(headers -> headers.setBearerAuth(token)).retrieve().toEntity(type);
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                throw unavailable(source);
            }
            return response.getBody();
        } catch (RestClientException | IllegalArgumentException exception) {
            throw unavailable(source);
        }
    }

    private static long count(BigDecimal value, String source) {
        if (value != null && value.signum() >= 0) {
            try {
                return value.longValueExact();
            } catch (ArithmeticException exception) {
                throw unavailable(source);
            }
        }
        throw unavailable(source);
    }

    private static ResponseStatusException unavailable(String source) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Không lấy được số liệu từ " + source + ".");
    }

    record Period(String period, @com.fasterxml.jackson.annotation.JsonAlias("received") BigDecimal receivedVnd, @com.fasterxml.jackson.annotation.JsonAlias("refunded") BigDecimal refundedVnd, Long ticketsSold, BigDecimal revenueVnd) {}
    record RecentOrder(long id, String pnrCode, String customerName, long tripId, String tripCode,
            BigDecimal totalPrice, String status, String bookedAt, String originalSeats,
            String bookingDate, int seatCount) {}
    record OrdersResponse(BigDecimal revenueVnd, BigDecimal ticketsSold, @com.fasterxml.jackson.annotation.JsonAlias("received") BigDecimal receivedVnd,
            @com.fasterxml.jackson.annotation.JsonAlias("refunded") BigDecimal refundedVnd, BigDecimal refundDue, BigDecimal amountDue, BigDecimal totalUsers,
            List<Period> daily, List<Period> monthly, List<RecentOrder> recentOrders) {}
    record BusesResponse(BigDecimal activeBuses, BigDecimal maintenanceBuses, BigDecimal inactiveBuses,
            BigDecimal totalTrips, List<String> maintenancePlates) {}
}
