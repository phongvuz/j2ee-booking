
package com.nhom.booking.auth.service;

import com.nhom.booking.auth.entity.OAuthIdentity;
import com.nhom.booking.auth.entity.OAuthProvider;
import com.nhom.booking.auth.entity.Role;
import com.nhom.booking.auth.entity.User;

import com.nhom.booking.auth.repository.OAuthIdentityRepository;
import com.nhom.booking.auth.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final OAuthIdentityRepository oauthIdentityRepository;

    /**
     * Find an existing OAuth account or register a new one.
     *
     * @param provider       GOOGLE or FACEBOOK
     * @param providerUserId Unique user ID provided by OAuth provider
     * @param email          User email returned by OAuth provider
     * @return Associated application User
     */
    @Transactional
    public User processOAuthLogin(
            OAuthProvider provider,
            String providerUserId,
            String email) {

        // Validate input
        if (provider == null) {
            throw new IllegalArgumentException(
                    "OAuth provider must not be null"
            );
        }

        if (providerUserId == null || providerUserId.isBlank()) {
            throw new IllegalArgumentException(
                    "OAuth provider user ID must not be empty"
            );
        }

        // 1. Check whether this OAuth identity already exists
        return oauthIdentityRepository
                .findByProviderAndProviderUserId(
                        provider,
                        providerUserId
                )
                .map(OAuthIdentity::getUser)
                .orElseGet(() ->
                        registerOAuthUser(provider, providerUserId, email)
                );
    }

    /**
     * Register a new application user and link OAuth identity.
     */
    private User registerOAuthUser(
            OAuthProvider provider,
            String providerUserId,
            String email) {

        // 2. Create a new application user
        User user = new User();

        user.setUsername(generateUniqueUsername());
        user.setPasswordHash(null);
        user.setRole(Role.AUTHENTICATED);

        User savedUser = userRepository.save(user);

        // 3. Create OAuth identity
        OAuthIdentity identity = new OAuthIdentity();

        identity.setUser(savedUser);
        identity.setProvider(provider);
        identity.setProviderUserId(providerUserId);
        identity.setEmail(email);

        oauthIdentityRepository.save(identity);

        return savedUser;
    }

    /**
     * Generate a unique username for OAuth users.
     */
    private String generateUniqueUsername() {

        String username;

        do {
            username = "oauth_" +
                    UUID.randomUUID()
                            .toString()
                            .replace("-", "");

        } while (userRepository.existsByUsername(username));

        return username;
    }
}
