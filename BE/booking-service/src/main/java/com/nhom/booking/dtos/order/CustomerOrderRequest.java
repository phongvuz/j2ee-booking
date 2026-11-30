package com.nhom.booking.dtos.order;

import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;

/** Khách không gửi userId hoặc tổng tiền. Hai dữ liệu đó do server quyết định. */
public record CustomerOrderRequest(@NotNull @Positive Long tripId,
        @NotBlank @Size(max = 150) String customerName,
        @NotBlank @Pattern(regexp = "^(0|\\+84)\\d{9}$") String customerPhone,
        @NotEmpty @Size(max = 5) List<@NotBlank @Pattern(regexp = "[12][ABC][1-9][0-9]?") String> seats,
        UUID holdOwnerToken) {
    public OrderCreateRequest forUser(long userId) {
        var request = new OrderCreateRequest();
        request.setUserId(userId); request.setTripId(tripId); request.setCustomerName(customerName);
        request.setCustomerPhone(customerPhone); request.setSeats(seats); request.setHoldOwnerToken(holdOwnerToken);
        return request;
    }
}
