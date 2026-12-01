package AuthService.api;

import AuthService.google.GoogleLoginContext;
import AuthService.service.*;
import AuthService.user.UserRepository;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AuthController {
    private final AuthService auth;
    private final GoogleAccountService google;
    private final AuthCodeService codes;
    private final UserRepository users;
    private final RSAKey key;
    private final boolean googleEnabled;
    private final String publicUrl;
    public AuthController(AuthService auth, GoogleAccountService google, AuthCodeService codes, UserRepository users, RSAKey key,
            @Value("${auth.google.enabled}") boolean googleEnabled, @Value("${auth.public-url}") String publicUrl) {
        this.auth = auth; this.google = google; this.codes = codes; this.users = users; this.key = key;
        this.googleEnabled = googleEnabled; this.publicUrl = publicUrl;
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> keys() { return new JWKSet(key.toPublicJWK()).toJSONObject(); }
    @GetMapping("/api/auth/health")
    public Map<String, String> health() { return Map.of("status", "UP", "service", "AuthService"); }
    @GetMapping("/api/auth/providers")
    public Map<String, Boolean> providers() { return Map.of("password", true, "google", googleEnabled); }

    @PostMapping("/api/auth/register")
    public ResponseEntity<AuthDtos.Tokens> register(@Valid @RequestBody AuthDtos.Register request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(auth.register(request));
    }
    @PostMapping("/api/auth/login")
    public ResponseEntity<AuthDtos.Tokens> login(@Valid @RequestBody AuthDtos.Login request) { return tokens(auth.login(request)); }
    @PostMapping("/api/auth/refresh")
    public ResponseEntity<AuthDtos.Tokens> refresh(@Valid @RequestBody AuthDtos.Refresh request) { return tokens(auth.refresh(request.refreshToken())); }
    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody AuthDtos.Refresh request) { auth.logout(request.refreshToken()); }
    @GetMapping("/api/auth/me")
    public ResponseEntity<AuthDtos.Profile> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(auth.me(jwt));
    }

    @GetMapping("/api/auth/google/start")
    public ResponseEntity<Void> googleStart(@RequestParam(required = false) String codeChallenge,
            @RequestParam(required = false) String ticket, HttpServletRequest request) {
        requireGoogle();
        GoogleLoginContext context;
        if (ticket != null && codeChallenge == null && ticket.length() <= 128) {
            var pending = codes.consume(ticket, "LINK_START", null);
            context = new GoogleLoginContext(pending.userId(), pending.challenge());
        } else if (ticket == null) {
            AuthCodeService.requireChallenge(codeChallenge);
            context = new GoogleLoginContext(null, codeChallenge);
        } else throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn codeChallenge hoặc ticket.");
        request.getSession(true).setAttribute(GoogleLoginContext.SESSION_ATTRIBUTE, context);
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                .location(URI.create(publicUrl + "/oauth2/authorization/google")).build();
    }
    @PostMapping("/api/auth/google/link/start")
    public Map<String, String> linkStart(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuthDtos.LinkStart request) {
        requireGoogle();
        return Map.of("authorizationUrl", publicUrl + "/api/auth/google/start?ticket=" + google.startLink(jwt, request));
    }
    @PostMapping("/api/auth/google/exchange")
    public ResponseEntity<AuthDtos.Tokens> exchange(@Valid @RequestBody AuthDtos.Exchange request) {
        requireGoogle(); return tokens(google.exchange(request));
    }

    @GetMapping("/api/admin/users")
    public Map<String, Object> users(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        auth.requireAdmin(jwt);
        if (page < 0 || size < 1 || size > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phân trang không hợp lệ.");
        var result = users.findAll(PageRequest.of(page, size, Sort.by("id"))).map(auth::profile);
        return Map.of("content", result.getContent(), "page", page, "size", size,
                "totalElements", result.getTotalElements(), "totalPages", result.getTotalPages());
    }
    @PatchMapping("/api/admin/users/{id}/role")
    public AuthDtos.Profile changeRole(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
            @Valid @RequestBody AuthDtos.RoleChange request) {
        return auth.changeRole(jwt, id, request.role());
    }
    private void requireGoogle() {
        if (!googleEnabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình đăng nhập Google.");
    }
    private ResponseEntity<AuthDtos.Tokens> tokens(AuthDtos.Tokens tokens) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tokens);
    }
}
