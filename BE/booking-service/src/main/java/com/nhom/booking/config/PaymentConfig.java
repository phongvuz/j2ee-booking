package com.nhom.booking.config;

import com.nhom.booking.services.payment.VnpayProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(VnpayProperties.class)
public class PaymentConfig {

    @Bean
    Clock bookingClock() {
        // PostgreSQL giữ độ chính xác đến microsecond.
        return Clock.tick(Clock.system(ZoneId.of("Asia/Ho_Chi_Minh")), Duration.ofNanos(1_000));
    }
}
