package com.nhom.booking.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentReviewResponse(String id, Long orderId, String pnr, String reference, BigDecimal amountVnd,
                                    Instant paidAt, Instant receivedAt, String method, String status,
                                    String refundReference, Instant resolvedAt) {
}
