package com.booking.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
public class InternalHttpConfig {
    @Bean
    @Order(1)
    SecurityFilterChain internalSecurity(HttpSecurity http,
            @Value("${INTERNAL_SERVICE_TOKEN:}") String secret) throws Exception {
        return http.securityMatcher("/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(rules -> rules.anyRequest().access((authentication, context) -> {
                    String token = context.getRequest().getHeader(ServiceHttp.TOKEN_HEADER);
                    return new AuthorizationDecision(!secret.isBlank() && token != null
                            && MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                                    token.getBytes(StandardCharsets.UTF_8)));
                }))
                .build();
    }

    @Bean
    ServiceHttp serviceHttp(@Value("${INTERNAL_SERVICE_TOKEN:}") String secret) {
        return new ServiceHttp(secret);
    }
}
