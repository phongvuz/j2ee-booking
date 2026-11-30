package AuthService.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.util.Assert;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.google.enabled", havingValue = "true")
public class GoogleConfig {
    @Bean
    ClientRegistrationRepository googleRegistration(
            @Value("${auth.google.client-id}") String clientId, @Value("${auth.google.client-secret}") String secret,
            @Value("${auth.google.redirect-uri}") String redirect, @Value("${auth.google.issuer}") String issuer,
            @Value("${auth.google.authorization-uri}") String authorize, @Value("${auth.google.token-uri}") String token,
            @Value("${auth.google.jwk-set-uri}") String keys, @Value("${auth.google.user-info-uri}") String info) {
        Assert.hasText(clientId, "Cần GOOGLE_CLIENT_ID khi bật Google login.");
        Assert.hasText(secret, "Cần GOOGLE_CLIENT_SECRET khi bật Google login.");
        var registration = ClientRegistration.withRegistrationId("google").clientName("Google")
                .clientId(clientId).clientSecret(secret).clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).redirectUri(redirect)
                .scope("openid", "email", "profile").authorizationUri(authorize).tokenUri(token).jwkSetUri(keys)
                .userInfoUri(info).userNameAttributeName("sub").issuerUri(issuer).build();
        return new InMemoryClientRegistrationRepository(registration);
    }

    @Bean
    OAuth2AuthorizationRequestResolver googleResolver(ClientRegistrationRepository registrations) {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }
}
