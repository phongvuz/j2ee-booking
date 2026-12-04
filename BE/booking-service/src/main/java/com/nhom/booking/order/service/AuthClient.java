package com.nhom.booking.order.service;

import com.booking.internal.ServiceHttp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

@Component
public class AuthClient {
    private final ServiceHttp http;
    private final String url;

    public AuthClient(ServiceHttp http, @Value("${AUTH_INTERNAL_URL:http://localhost:8090}") String url) {
        this.http = http;
        this.url = url + "/internal/accounts";
    }

    public boolean canBook(long id) {
        return http.request(HttpMethod.GET, url + "/" + id + "/bookable", null, Boolean.class);
    }

    public long count() {
        return http.request(HttpMethod.GET, url + "/count", null, Long.class);
    }
}
