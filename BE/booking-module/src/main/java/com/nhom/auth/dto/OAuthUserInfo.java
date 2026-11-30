package com.nhom.booking.auth.dto;

public record OAuthUserInfo(
        String provider,
        String providerUserId,
        String email,
        String name,
        String picture
) {
}
