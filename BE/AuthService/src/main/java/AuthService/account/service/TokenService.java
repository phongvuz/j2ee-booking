package AuthService.account.service;

import AuthService.account.dto.AuthDtos;
import AuthService.account.entity.User;
import AuthService.account.repository.UserIdentityRepository;
import com.nimbusds.jose.jwk.RSAKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private final JwtEncoder encoder;
    private final RSAKey key;
    private final JdbcClient db;
    private final UserIdentityRepository identities;
    private final String issuer;
    private final long accessSeconds;
    private final long refreshDays;
    private static final SecureRandom RANDOM = new SecureRandom();

    public TokenService(JwtEncoder encoder, RSAKey key, JdbcClient db, UserIdentityRepository identities,
            @Value("${auth.issuer}") String issuer, @Value("${auth.access-token-seconds}") long accessSeconds,
            @Value("${auth.refresh-token-days}") long refreshDays) {
        if (accessSeconds < 60 || accessSeconds > 3600 || refreshDays < 1 || refreshDays > 90) {
            throw new IllegalArgumentException("Access token cần 60–3600 giây; refresh token cần 1–90 ngày.");
        }
        this.encoder = encoder; this.key = key; this.db = db; this.identities = identities;
        this.issuer = issuer; this.accessSeconds = accessSeconds; this.refreshDays = refreshDays;
    }

    /** Caller giữ transaction: không trả token nếu việc lưu refresh token thất bại. */
    public AuthDtos.Tokens issue(User user, UUID family) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(issuer).subject(user.getId().toString())
                .audience(List.of("auth-service", "trip-service", "booking-service", "employee-service"))
                .issuedAt(now).expiresAt(now.plusSeconds(accessSeconds)).id(UUID.randomUUID().toString())
                .claim("userId", user.getId()).claim("role", user.getRole().name())
                .claim("version", user.getTokenVersion()).build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.getKeyID()).build();
        String access = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        String refresh = randomToken();
        db.sql("""
                INSERT INTO auth_refresh_tokens(token_hash,user_id,family_id,expires_at)
                VALUES (?,?,?,?)
                """).params(hash(refresh), user.getId(), family, now.plusSeconds(refreshDays * 86400).atOffset(java.time.ZoneOffset.UTC)).update();
        return new AuthDtos.Tokens(access, "Bearer", accessSeconds, refresh,
                AuthDtos.Profile.from(user, identities.existsByUserIdAndProvider(user.getId(), "GOOGLE")));
    }

    public static String randomToken() {
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public static String hash(String value) {
        return java.util.HexFormat.of().formatHex(digest(value));
    }
    public static String challenge(String verifier) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest(verifier));
    }
    private static byte[] digest(String value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
