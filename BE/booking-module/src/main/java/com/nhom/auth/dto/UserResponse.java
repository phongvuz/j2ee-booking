package com.nhom.booking.auth.dto;

public record UserResponse(
        Long id,
        String username,
        String role
) {
}
