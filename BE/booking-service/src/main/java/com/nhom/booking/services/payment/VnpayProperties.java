package com.nhom.booking.services.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties("app.vnpay")
public record VnpayProperties(String tmnCode, String hashSecret, URI returnUrl) {
}
