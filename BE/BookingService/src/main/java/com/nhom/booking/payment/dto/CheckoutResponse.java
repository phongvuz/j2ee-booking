package com.nhom.booking.payment.dto;

import java.time.Instant;

public record CheckoutResponse(String reference, String paymentUrl, Instant expiresAt) {
}
