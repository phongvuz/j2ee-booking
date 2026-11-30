package com.nhom.booking.dtos.payment;

import com.nhom.booking.entities.PaymentMethod;
import jakarta.validation.constraints.NotNull;

public record CounterPaymentRequest(@NotNull PaymentMethod method) {
}
