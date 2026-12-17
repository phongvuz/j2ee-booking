package com.nhom.booking.payment.dto;

import com.nhom.booking.payment.entity.PaymentMethod;
import jakarta.validation.constraints.NotNull;

public record CounterPaymentRequest(@NotNull PaymentMethod method) {
}
