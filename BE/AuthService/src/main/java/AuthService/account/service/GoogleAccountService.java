package AuthService.account.service;

import AuthService.account.dto.AuthDtos;
import AuthService.account.entity.Role;
import AuthService.account.entity.User;
import AuthService.account.entity.UserIdentity;
import AuthService.account.entity.UserStatus;
import AuthService.account.repository.UserIdentityRepository;
import AuthService.account.repository.UserRepository;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GoogleAccountService {
    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final AuthService auth;
    private final AuthCodeService codes;
    private final TokenService tokens;

    public GoogleAccountService(UserRepository users, UserIdentityRepository identities, AuthService auth,
            AuthCodeService codes, TokenService tokens) {
        this.users = users; this.identities = identities; this.auth = auth; this.codes = codes; this.tokens = tokens;
    }

    @Transactional
    public String startLink(Jwt jwt, AuthDtos.LinkStart request) {
        User user = auth.current(jwt);
        auth.requirePassword(user, request.password());
        if (identities.existsByUserIdAndProvider(user.getId(), "GOOGLE")) throw conflict("google_already_linked");
        return codes.create(user.getId(), "LINK_START", request.codeChallenge());
    }

    /** Spring Security đã kiểm chữ ký, issuer, audience, expiry và nonce trước khi gọi. */
    @Transactional
    public String finish(OidcIdToken google, Long linkUserId, String challenge) {
        String subject = google.getSubject();
        String email = google.getEmail();
        if (!Boolean.TRUE.equals(google.getEmailVerified()) || email == null || email.isBlank()
                || subject == null || subject.isBlank() || subject.length() > 255 || email.length() > 254) {
            throw conflict("google_email_not_verified");
        }
        email = email.strip().toLowerCase(Locale.ROOT);
        var identity = identities.findByProviderAndProviderSubject("GOOGLE", subject);
        User user;
        if (linkUserId != null) {
            user = activeUser(linkUserId);
            if (identity.isPresent() && identity.get().getUserId() != linkUserId) throw conflict("google_already_linked");
            if (identity.isEmpty()) {
                if (identities.existsByUserIdAndProvider(user.getId(), "GOOGLE")) throw conflict("google_already_linked");
                identities.saveAndFlush(new UserIdentity(user.getId(), subject, email));
            }
            if (email.equalsIgnoreCase(user.getEmail())) user.verifyEmail();
        } else if (identity.isPresent()) {
            user = activeUser(identity.get().getUserId());
        } else {
            // Trùng email chưa chứng minh đây là chủ tài khoản mật khẩu đã có.
            if (users.findByEmailIgnoreCase(email).isPresent()) throw conflict("account_link_required");
            String name = google.getFullName();
            if (name == null || name.isBlank()) name = email;
            if (name.length() > 150) name = name.substring(0, 150);
            user = users.saveAndFlush(new User("google_" + UUID.randomUUID(), email, name, null, Role.CLIENT));
            user.verifyEmail();
            identities.saveAndFlush(new UserIdentity(user.getId(), subject, email));
        }
        return codes.create(user.getId(), "EXCHANGE", challenge);
    }

    @Transactional
    public AuthDtos.Tokens exchange(AuthDtos.Exchange request) {
        var pending = codes.consume(request.code(), "EXCHANGE", request.codeVerifier());
        return tokens.issue(activeUser(pending.userId()), UUID.randomUUID());
    }
    private User activeUser(long id) {
        User user = users.findForUpdate(id).orElseThrow(AuthService::badCredentials);
        if (user.getStatus() != UserStatus.ACTIVE) throw conflict("account_unavailable");
        return user;
    }
    private static ResponseStatusException conflict(String code) { return new ResponseStatusException(HttpStatus.CONFLICT, code); }
}
