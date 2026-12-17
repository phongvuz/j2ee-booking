package com.nhom.booking.trip.service;

import com.booking.internal.ServiceHttp;
import com.nhom.booking.trip.entity.Trip;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

@Component
public class TripClient {
    private final ServiceHttp http;
    private final String url;

    public TripClient(ServiceHttp http, @Value("${TRIP_INTERNAL_URL:http://localhost:8080}") String url) {
        this.http = http;
        this.url = url + "/internal/trips";
    }

    public Trip get(long id) {
        return http.request(HttpMethod.GET, url + "/" + id, null, Trip.class);
    }

    public Trip lock(long id) {
        return http.guard(url + "/" + id + "/guard", Trip.class);
    }

    private record BookableRequest(List<Long> ids, Instant now) {}

    public Set<Long> bookable(List<Long> ids, Instant now) {
        if (ids.isEmpty()) return Set.of();
        return Set.of(http.request(HttpMethod.POST, url + "/bookable", new BookableRequest(ids, now), Long[].class));
    }
}
