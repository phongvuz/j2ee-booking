package com.nhom.booking.dtos.payment;

import com.nhom.booking.dtos.order.OrderCreateRequest;
import com.nhom.booking.entities.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CounterOrderRequest(@Valid @NotNull OrderCreateRequest order, PaymentMethod paymentMethod) {
}
