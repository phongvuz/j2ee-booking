package AuthService.account.service;

import AuthService.account.dto.AuthDtos;
import AuthService.account.entity.Role;
import AuthService.account.entity.User;
import AuthService.account.entity.UserStatus;
import AuthService.account.repository.UserIdentityRepository;
import AuthService.account.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final JdbcClient db;
    private final String dummyHash;

    public AuthService(UserRepository users, UserIdentityRepository identities, PasswordEncoder passwords,
            TokenService tokens, JdbcClient db) {
        this.users = users; this.identities = identities; this.passwords = passwords;
        this.tokens = tokens; this.db = db;
        // Tài khoản không tồn tại vẫn chạy BCrypt để giảm khác biệt thời gian phản hồi.
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public AuthDtos.Tokens register(AuthDtos.Register request) {
        validatePassword(request.password());
        if (users.findByUsernameIgnoreCase(request.username()).isPresent()
                || users.findByEmailIgnoreCase(request.email()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tài khoản hoặc email đã được sử dụng.");
        }
        // Không nhận role từ request: đăng ký công khai luôn tạo CLIENT.
        User user = users.saveAndFlush(new User(request.username(), request.email(), request.fullName(),
                passwords.encode(request.password()), Role.CLIENT));
        return tokens.issue(user, UUID.randomUUID());
    }

    @Transactional
    public AuthDtos.Tokens login(AuthDtos.Login request) {
        String identifier = request.username().strip();
        User user = users.findForLogin(identifier, identifier.contains("@")).orElse(null);
        String hash = user == null || user.getPasswordHash() == null ? dummyHash : user.getPasswordHash();
        boolean matches = passwordMatches(request.password(), hash);
        if (user == null || user.getPasswordHash() == null || !matches || user.getStatus() != UserStatus.ACTIVE) {
            throw badCredentials();
        }
        return tokens.issue(user, UUID.randomUUID());
    }

    // Phải COMMIT việc thu hồi cả family khi phát hiện token đã dùng lại, dù HTTP trả 401.
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthDtos.Tokens refresh(String rawToken) {
        lockRefreshUser(rawToken);
        RefreshRow row = refreshForUpdate(rawToken);
        if (row == null) throw new InvalidRefreshTokenException();
        User user = users.findForUpdate(row.userId()).orElse(null);
        if (row.revoked() || !row.expiresAt().toInstant().isAfter(Instant.now())
                || user == null || user.getStatus() != UserStatus.ACTIVE) {
            revokeFamily(row.family());
            throw new InvalidRefreshTokenException();
        }
        db.sql("UPDATE auth_refresh_tokens SET revoked_at = CURRENT_TIMESTAMP WHERE token_hash = ?")
                .param(TokenService.hash(rawToken)).update();
        return tokens.issue(user, row.family());
    }

    @Transactional
    public void logout(String rawToken) {
        lockRefreshUser(rawToken);
        RefreshRow row = refreshForUpdate(rawToken);
        if (row != null) revokeFamily(row.family());
    }

    @Transactional(readOnly = true)
    public AuthDtos.Profile me(Jwt jwt) { return profile(current(jwt)); }

    @Transactional(readOnly = true)
    public AuthDtos.AccountPage listAccounts(Jwt jwt, int page, int size) {
        requireAdmin(jwt);
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phân trang không hợp lệ.");
        }
        var result = users.findAll(PageRequest.of(page, size, Sort.by("id"))).map(this::profile);
        return new AuthDtos.AccountPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    public boolean canBook(long id) {
        return users.findById(id)
                .filter(user -> user.getRole() == Role.CLIENT && user.getStatus() == UserStatus.ACTIVE)
                .isPresent();
    }

    public long countAccounts() {
        return users.count();
    }

    public AuthDtos.Profile profile(User user) {
        return AuthDtos.Profile.from(user, identities.existsByUserIdAndProvider(user.getId(), "GOOGLE"));
    }

    public User current(Jwt jwt) {
        try {
            long id = Long.parseLong(jwt.getSubject());
            User user = users.findById(id).orElseThrow(AuthService::badCredentials);
            Number version = jwt.getClaim("version");
            if (user.getStatus() != UserStatus.ACTIVE || !user.getRole().name().equals(jwt.getClaimAsString("role"))
                    || version == null || version.longValue() != user.getTokenVersion()) throw badCredentials();
            return user;
        } catch (NumberFormatException exception) { throw badCredentials(); }
    }

    public void requireAdmin(Jwt jwt) {
        if (current(jwt).getRole() != Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cần quyền ADMIN.");
    }

    @Transactional
    public AuthDtos.Profile changeRole(Jwt jwt, long id, Role role) {
        requireAdmin(jwt);
        User user = accountForUpdate(id);
        if (user.getRole() == role) return profile(user);
        if (user.getRole() == Role.ADMIN || role == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ có thể đổi quyền giữa CLIENT và STAFF.");
        }
        user.changeRole(role);
        revokeAccountSessions(id);
        return profile(user);
    }

    @Transactional
    public AuthDtos.Profile changeStatus(Jwt jwt, long id, UserStatus status) {
        requireAdmin(jwt);
        User user = accountForUpdate(id);
        if (user.getRole() == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ có thể khóa hoặc mở khóa tài khoản khách hàng và nhân viên.");
        }
        if (user.getStatus() != status) {
            user.changeStatus(status);
            revokeAccountSessions(id);
        }
        return profile(user);
    }

    private User accountForUpdate(long id) {
        return users.findForUpdate(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
    }

    private void revokeAccountSessions(long id) {
        db.sql("UPDATE auth_refresh_tokens SET revoked_at = CURRENT_TIMESTAMP WHERE user_id = ? AND revoked_at IS NULL")
                .param(id).update();
    }

    public void requirePassword(User user, String password) {
        if (user.getPasswordHash() == null || !passwordMatches(password, user.getPasswordHash())) throw badCredentials();
    }

    private boolean passwordMatches(String raw, String hash) {
        // BCrypt chỉ xử lý tối đa 72 byte, không âm thầm chấp nhận phần mật khẩu bị cắt.
        if (raw.getBytes(StandardCharsets.UTF_8).length > 72) return false;
        try { return passwords.matches(raw, hash); }
        catch (IllegalArgumentException legacyInvalidHash) { return false; }
    }

    public static void validatePassword(String password) {
        if (password == null || password.length() < 6 || password.isBlank()
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu cần ít nhất 6 ký tự và tối đa 72 byte UTF-8.");
        }
    }
    public static ResponseStatusException badCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thông tin đăng nhập không hợp lệ.");
    }

    private RefreshRow refreshForUpdate(String rawToken) {
        return db.sql("SELECT user_id,family_id,expires_at,revoked_at FROM auth_refresh_tokens WHERE token_hash = ? FOR UPDATE")
                .param(TokenService.hash(rawToken)).query((rs, row) -> new RefreshRow(rs.getLong("user_id"),
                        rs.getObject("family_id", UUID.class), rs.getObject("expires_at", OffsetDateTime.class),
                        rs.getObject("revoked_at") != null)).optional().orElse(null);
    }
    private void lockRefreshUser(String rawToken) {
        // Cùng thứ tự khóa user -> token cho refresh/logout, kể cả token cũ trong một family.
        db.sql("SELECT user_id FROM auth_refresh_tokens WHERE token_hash = ?").param(TokenService.hash(rawToken))
                .query(Long.class).optional().ifPresent(id -> users.findForUpdate(id));
    }
    private void revokeFamily(UUID family) {
        db.sql("UPDATE auth_refresh_tokens SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP) WHERE family_id = ?")
                .param(family).update();
    }
    private record RefreshRow(long userId, UUID family, OffsetDateTime expiresAt, boolean revoked) {}
}
