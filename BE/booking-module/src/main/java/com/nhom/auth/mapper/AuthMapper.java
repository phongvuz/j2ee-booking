
package com.nhom.booking.auth.mapper;

import com.nhom.booking.auth.dto.AuthResponse;
import com.nhom.booking.auth.dto.OAuthUserInfo;
import com.nhom.booking.auth.dto.UserResponse;
import com.nhom.booking.auth.entity.OAuthProvider;
import com.nhom.booking.auth.entity.User;

import org.springframework.stereotype.Component;

@Component
public class AuthMapper {

    /**
     * Convert User entity to UserResponse DTO.
     */
    public UserResponse toUserResponse(User user) {

        if (user == null) {
            return null;
        }

        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getRole().name()
        );
    }

    /**
     * Convert normalized OAuth information into DTO.
     */
    public OAuthUserInfo toOAuthUserInfo(
            OAuthProvider provider,
            String providerUserId,
            String email,
            String name,
            String picture) {

        return new OAuthUserInfo(
                provider.name(),
                providerUserId,
                email,
                name,
                picture
        );
    }

    /**
     * Build AuthResponse after JWT issuance.
     */
    public AuthResponse toAuthResponse(
            String accessToken,
            long expiresIn,
            User user) {

        return new AuthResponse(
                accessToken,
                "Bearer",
                expiresIn,
                toUserResponse(user)
        );
    }
}
