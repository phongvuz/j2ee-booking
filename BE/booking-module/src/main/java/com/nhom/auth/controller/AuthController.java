
package com.nhom.booking.auth.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    /**
     * Get current authenticated user.
     *
     * This endpoint will be updated to return our own
     * UserResponse DTO after the JWT and AuthService
     * implementations are completed.
     */
    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(
            Authentication authentication) {

        if (authentication == null ||
                !authentication.isAuthenticated()) {
            return ResponseEntity
                    .status(401)
                    .body(Map.of("message", "Unauthenticated"));
        }

        return ResponseEntity.ok(
                Map.of(
                        "authenticated", true,
                        "principal", authentication.getName()
                )
        );
    }

    /**
     * Logout endpoint.
     *
     * JWT is stateless, so the client must remove its token.
     * Token revocation/blacklisting can be implemented later
     * if required.
     */
    @PostMapping("/logout")
    public ResponseEntity<?> logout() {

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "message", "Logout successful. Please remove your access token."
                )
        );
    }
}
