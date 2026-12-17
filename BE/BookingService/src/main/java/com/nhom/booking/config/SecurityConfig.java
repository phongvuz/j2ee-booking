package com.nhom.booking.config;

import jakarta.servlet.DispatcherType;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfig {

    private static final String ORDERS = "/api/v1/orders";

    @Bean
    SecurityFilterChain bookingSecurity(HttpSecurity http) throws Exception {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            if ("ADMIN".equals(role)) {
                return List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_STAFF"));
            }
            if ("STAFF".equals(role)) {
                return List.of(new SimpleGrantedAuthority("ROLE_STAFF"));
            }
            // Auth supplies the local users.id as sub for customers.
            if ("CLIENT".equals(role) && jwt.getSubject().matches("[1-9][0-9]{0,18}")) {
                try {
                    Long.parseLong(jwt.getSubject());
                    return List.of(new SimpleGrantedAuthority("ROLE_CLIENT"));
                } catch (NumberFormatException ignored) {
                    return List.of();
                }
            }
            return List.of();
        });

        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable) // Identity is sent in Authorization, never in a cookie.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers("/api/v1/customer/orders", "/api/v1/customer/orders/**").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/api/v1/trips/*/booked-seats", ORDERS + "/search").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/vnpay/ipn",
                                "/api/v1/payments/vnpay/return", "/api/v1/payments/vnpay/status").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/vnpay", "/api/v1/payments/vnpay/return").permitAll()
                        .requestMatchers(HttpMethod.POST, ORDERS).permitAll()
                        .requestMatchers(HttpMethod.GET, ORDERS + "/mine").hasRole("CLIENT")
                        .requestMatchers(HttpMethod.GET, ORDERS + "/stats").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, ORDERS).hasRole("STAFF")
                        .requestMatchers(HttpMethod.GET, ORDERS + "/{id}").hasAnyRole("CLIENT", "STAFF")
                        .requestMatchers(HttpMethod.DELETE, ORDERS + "/{id}").hasAnyRole("CLIENT", "STAFF")
                        .requestMatchers(HttpMethod.PUT, ORDERS + "/{id}").hasRole("STAFF")
                        .requestMatchers(HttpMethod.POST, ORDERS + "/{id}/counter-payments").hasRole("STAFF")
                        .requestMatchers(HttpMethod.POST, ORDERS + "/counter").hasRole("STAFF")
                        .requestMatchers(HttpMethod.DELETE, ORDERS + "/{id}/tickets/{ticketId}").hasRole("STAFF")
                        .requestMatchers(HttpMethod.POST, ORDERS + "/{id}/tickets/{ticketId}/restore").hasRole("STAFF")
                        .requestMatchers(HttpMethod.PUT, ORDERS + "/{id}/tickets/{ticketId}/refunds/{cancellationId}").hasRole("STAFF")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/review", "/api/v1/payments/ledger").hasRole("STAFF")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/payments/review/{id}/refund").hasRole("STAFF")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }

    @Bean
    JwtDecoder bookingJwtDecoder(@Value("${app.jwt.issuer}") String issuer,
                                 @Value("${app.jwt.jwks-uri}") String jwksUri,
                                 @Value("${app.jwt.audience}") String audience) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri).jwsAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, values -> values != null && values.contains(audience)),
                new JwtClaimValidator<String>(JwtClaimNames.SUB, sub -> sub != null && !sub.isBlank() && sub.length() <= 255),
                new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull)));
        return decoder;
    }
}
