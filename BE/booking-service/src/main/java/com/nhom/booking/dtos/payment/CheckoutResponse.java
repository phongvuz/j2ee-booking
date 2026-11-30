package com.nhom.booking.dtos.payment;

import java.time.Instant;

public record CheckoutResponse(String reference, String paymentUrl, Instant expiresAt) {
}
