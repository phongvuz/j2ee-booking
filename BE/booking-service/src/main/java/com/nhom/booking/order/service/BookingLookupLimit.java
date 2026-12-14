package com.nhom.booking.order.service;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class BookingLookupLimit {

    private static final int WINDOW_SECONDS = 60;
    private static final int KEY_LIMIT = 20;
    private static final int SOURCE_LIMIT = 60;
    private static final int MAX_COUNTERS = 4096;

    private final Map<String, Integer> attempts = new HashMap<>();
    private long resetAt;

    public int retryAfter(String phone, String source) {
        return retryAfterForKey("phone:" + phone, source);
    }

    public int retryAfterLookup(String pnr, String source) {
        return retryAfterForKey("pnr:" + pnr.toUpperCase(Locale.ROOT), source);
    }

    // ponytail: one JVM holds the counters. Use shared counters when running multiple replicas.
    private synchronized int retryAfterForKey(String key, String source) {
        long now = System.currentTimeMillis();
        if (now >= resetAt) {
            attempts.clear();
            resetAt = now + WINDOW_SECONDS * 1000L;
        }
        String sourceKey = "source:" + source;
        int newCounters = (attempts.containsKey(key) ? 0 : 1) + (attempts.containsKey(sourceKey) ? 0 : 1);
        if (attempts.getOrDefault(key, 0) >= KEY_LIMIT
                || attempts.getOrDefault(sourceKey, 0) >= SOURCE_LIMIT
                || attempts.size() + newCounters > MAX_COUNTERS) {
            return (int) ((resetAt - now + 999) / 1000);
        }
        attempts.merge(key, 1, Integer::sum);
        attempts.merge(sourceKey, 1, Integer::sum);
        return 0;
    }
}
