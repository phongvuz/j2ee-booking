package com.nhom.booking.auth.repository;

import com.nhom.booking.auth.entity.OAuthIdentity;
import com.nhom.booking.auth.entity.OAuthProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OAuthIdentityRepository
        extends JpaRepository<OAuthIdentity, Long> {

    Optional<OAuthIdentity> findByProviderAndProviderUserId(
            OAuthProvider provider,
            String providerUserId
    );

    boolean existsByProviderAndProviderUserId(
            OAuthProvider provider,
            String providerUserId
    );
}