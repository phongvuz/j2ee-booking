package com.nhom.booking.config;

import com.nhom.booking.services.payment.VnpayProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(VnpayProperties.class)
public class PaymentConfig {

    @Bean
    Clock bookingClock() {
        return Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));
    }
}
