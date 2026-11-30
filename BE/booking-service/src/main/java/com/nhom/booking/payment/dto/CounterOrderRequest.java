package com.nhom.booking.payment.dto;

import com.nhom.booking.order.dto.OrderCreateRequest;
import com.nhom.booking.payment.entity.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CounterOrderRequest(@Valid @NotNull OrderCreateRequest order, PaymentMethod paymentMethod) {
}
