package com.nhom.booking.order.dto;

import com.nhom.booking.order.entity.OrderStatus;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

public record OrderFilters(
        @Size(max = 150) String keyword,
        @Size(max = 30) String pnr,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        @Positive Long tripId,
        OrderStatus status,
        Boolean refunded
) {
}
