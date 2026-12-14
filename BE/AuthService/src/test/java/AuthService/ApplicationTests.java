package AuthService;

import AuthService.account.service.AuthService;
import AuthService.account.service.TokenService;
import AuthService.config.SigningKeyConfig;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class ApplicationTests {
    @TempDir Path temporary;

    @Test
    void signingKeyPersistsAcrossRestartsAndPublicKeyHasNoPrivatePart() throws Exception {
        var config = new SigningKeyConfig();
        String path = temporary.resolve("keys/rsa.json").toString();
        var first = config.signingKey(path);
        var second = config.signingKey(path);
        assertThat(first.getKeyID()).isEqualTo(second.getKeyID());
        assertThat(first.toPublicJWK().isPrivate()).isFalse();
        assertThat(first.toRSAPrivateKey().getModulus()).isEqualTo(second.toRSAPrivateKey().getModulus());
        var header = org.springframework.security.oauth2.jwt.JwsHeader.with(
                org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).keyId(first.getKeyID()).build();
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().subject("123")
                .issuedAt(java.time.Instant.now()).expiresAt(java.time.Instant.now().plusSeconds(60)).build();
        String token = config.jwtEncoder(first).encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(header, claims)).getTokenValue();
        var decoded = org.springframework.security.oauth2.jwt.NimbusJwtDecoder.withPublicKey(second.toRSAPublicKey()).build().decode(token);
        assertThat(decoded.getSubject()).isEqualTo("123");
    }

    @Test
    void passwordRequiresSixCharactersAndAtMost72Utf8Bytes() {
        assertThatCode(() -> AuthService.validatePassword("V6pass")).doesNotThrowAnyException();
        assertThatThrownBy(() -> AuthService.validatePassword("short"))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(() -> AuthService.validatePassword("ậ".repeat(25)))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }

    @Test
    void pkceMatchesTheRfc7636Example() {
        assertThat(TokenService.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
                .isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }
}
