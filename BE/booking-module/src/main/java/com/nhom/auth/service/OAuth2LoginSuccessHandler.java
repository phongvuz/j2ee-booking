
package com.nhom.booking.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.nhom.booking.auth.dto.AuthResponse;
import com.nhom.booking.auth.entity.User;
import com.nhom.booking.auth.mapper.AuthMapper;
import com.nhom.booking.auth.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import org.springframework.stereotype.Component;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class OAuth2LoginSuccessHandler
        implements AuthenticationSuccessHandler {

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final AuthMapper authMapper;
    private final ObjectMapper objectMapper;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication)
            throws IOException, ServletException {

        OAuth2User oauth2User =
                (OAuth2User) authentication.getPrincipal();

        String providerUserId = oauth2User.getName();

        // Resolve the application user ID from our OAuth principal
        // This will be adjusted to use an explicit app user ID
        // principal in the next integration step.
        User user = resolveApplicationUser(authentication);

        // Generate JWT
        String accessToken = jwtService.generateToken(user);

        // Convert application User into AuthResponse
        AuthResponse authResponse = authMapper.toAuthResponse(
                accessToken,
                jwtService.getExpirationSeconds(),
                user
        );

        // Return JSON
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        objectMapper.writeValue(
                response.getWriter(),
                authResponse
        );
    }

    private User resolveApplicationUser(Authentication authentication) {

        OAuth2User oauth2User =
                (OAuth2User) authentication.getPrincipal();

        String providerUserId = oauth2User.getName();

        // This implementation is intentionally incomplete:
        // the provider ID is not the application User ID.
        // We will replace it with a principal carrying the
        // application User ID before final integration.

        throw new UnsupportedOperationException(
                "Application user resolution must be integrated "
                        + "with CustomOAuth2UserService"
        );
    }
}
