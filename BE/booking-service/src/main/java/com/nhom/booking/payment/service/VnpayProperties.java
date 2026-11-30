package com.nhom.booking.payment.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;

@ConfigurationProperties("app.vnpay")
public record VnpayProperties(String tmnCode, String hashSecret, URI paymentUrl, URI returnUrl) {
}
