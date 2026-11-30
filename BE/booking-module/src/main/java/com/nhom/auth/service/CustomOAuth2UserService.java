
package com.nhom.booking.auth.service;

import com.nhom.booking.auth.dto.OAuthUserInfo;
import com.nhom.booking.auth.entity.OAuthProvider;
import com.nhom.booking.auth.entity.User;
import com.nhom.booking.auth.mapper.AuthMapper;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService
        implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final AuthService authService;
    private final AuthMapper authMapper;

    private final DefaultOAuth2UserService delegate =
            new DefaultOAuth2UserService();

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest)
            throws OAuth2AuthenticationException {

        // 1. Delegate authentication-related user retrieval
        OAuth2User oauth2User = delegate.loadUser(userRequest);

        // 2. Identify the provider
        String registrationId = userRequest
                .getClientRegistration()
                .getRegistrationId();

        OAuthProvider provider = resolveProvider(registrationId);

        // 3. Extract provider-specific information
        Map<String, Object> attributes = oauth2User.getAttributes();

        String providerUserId = extractProviderUserId(
                provider,
                attributes
        );

        String email = extractEmail(attributes);

        String name = extractName(attributes);

        String picture = extractPicture(attributes);

        // 4. Normalize provider information
        OAuthUserInfo oauthUserInfo =
                authMapper.toOAuthUserInfo(
                        provider,
                        providerUserId,
                        email,
                        name,
                        picture
                );

        // 5. Find or register application user
        User user = authService.processOAuthLogin(
                provider,
                oauthUserInfo.providerUserId(),
                oauthUserInfo.email()
        );

        // 6. Return an OAuth2User recognized by Spring Security
        return new DefaultOAuth2User(
                Collections.singleton(
                        new SimpleGrantedAuthority(
                                "ROLE_" + user.getRole().name()
                        )
                ),
                attributes,
                getNameAttributeKey(provider)
        );
    }

    private OAuthProvider resolveProvider(String registrationId) {

        return switch (registrationId.toLowerCase()) {
            case "google" -> OAuthProvider.GOOGLE;
            case "facebook" -> OAuthProvider.FACEBOOK;
            default -> throw new OAuth2AuthenticationException(
                    "Unsupported OAuth2 provider: " + registrationId
            );
        };
    }

    private String extractProviderUserId(
            OAuthProvider provider,
            Map<String, Object> attributes) {

        String key = getNameAttributeKey(provider);

        Object value = attributes.get(key);

        if (value == null) {
            throw new OAuth2AuthenticationException(
                    "Missing provider user ID"
            );
        }

        return value.toString();
    }

    private String extractEmail(Map<String, Object> attributes) {

        Object value = attributes.get("email");

        return value != null ? value.toString() : null;
    }

    private String extractName(Map<String, Object> attributes) {

        Object value = attributes.get("name");

        return value != null ? value.toString() : null;
    }

    private String extractPicture(Map<String, Object> attributes) {

        Object picture = attributes.get("picture");

        // Google commonly returns picture as a String URL
        if (picture instanceof String pictureUrl) {
            return pictureUrl;
        }

        // Facebook commonly returns picture as a nested object
        if (picture instanceof Map<?, ?> pictureMap) {

            Object data = pictureMap.get("data");

            if (data instanceof Map<?, ?> dataMap) {

                Object url = dataMap.get("url");

                if (url != null) {
                    return url.toString();
                }
            }
        }

        return null;
    }

    private String getNameAttributeKey(OAuthProvider provider) {

        return switch (provider) {
            case GOOGLE -> "sub";
            case FACEBOOK -> "id";
        };
    }
}
