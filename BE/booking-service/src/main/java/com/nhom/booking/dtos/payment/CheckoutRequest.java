package com.nhom.booking.dtos.payment;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CheckoutRequest(
        @NotBlank @Size(max = 30) String pnr,
        @NotBlank @Size(max = 20) String phone,
        @Email @Size(max = 254) String email
) {
}
