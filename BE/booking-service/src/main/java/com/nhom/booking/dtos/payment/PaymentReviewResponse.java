package com.nhom.booking.dtos.payment;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentReviewResponse(String id, Long orderId, String reference, BigDecimal amountVnd,
                                    Instant paidAt, Instant receivedAt) {
}
