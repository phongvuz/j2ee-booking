package AuthService.account.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthCodeService {
    private final JdbcClient db;
    public AuthCodeService(JdbcClient db) { this.db = db; }
    public record Pending(long userId, String challenge) {}

    @Transactional
    public String create(long userId, String purpose, String challenge) {
        requireChallenge(challenge);
        String raw = TokenService.randomToken();
        db.sql("INSERT INTO auth_codes(code_hash,user_id,purpose,code_challenge,expires_at) VALUES (?,?,?,?,?)")
                .params(TokenService.hash(raw), userId, purpose, challenge, Instant.now().plusSeconds(60).atOffset(ZoneOffset.UTC)).update();
        return raw;
    }

    @Transactional
    public Pending consume(String rawCode, String purpose, String verifier) {
        var pending = db.sql("SELECT user_id, code_challenge, expires_at, used_at FROM auth_codes WHERE code_hash = ? AND purpose = ? FOR UPDATE")
                .params(TokenService.hash(rawCode), purpose).query((rs, row) -> {
                    if (rs.getObject("used_at") != null
                            || !rs.getObject("expires_at", OffsetDateTime.class).toInstant().isAfter(Instant.now())) return null;
                    return new Pending(rs.getLong("user_id"), rs.getString("code_challenge"));
                }).optional().orElseThrow(AuthCodeService::invalidCode);
        if ("EXCHANGE".equals(purpose) && !MessageDigest.isEqual(pending.challenge().getBytes(StandardCharsets.US_ASCII),
                TokenService.challenge(verifier).getBytes(StandardCharsets.US_ASCII))) throw invalidCode();
        db.sql("UPDATE auth_codes SET used_at = CURRENT_TIMESTAMP WHERE code_hash = ?").param(TokenService.hash(rawCode)).update();
        return pending;
    }
    public static void requireChallenge(String challenge) {
        if (challenge == null || !challenge.matches("[A-Za-z0-9_-]{43}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cần code_challenge S256 của phiên đăng nhập.");
        }
    }
    private static ResponseStatusException invalidCode() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Mã đăng nhập không hợp lệ hoặc đã hết hạn.");
    }
}
