package AuthService.account.controller;

import AuthService.account.dto.AuthDtos;
import AuthService.account.google.GoogleLoginContext;
import AuthService.account.service.AuthCodeService;
import AuthService.account.service.AuthService;
import AuthService.account.service.GoogleAccountService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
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
    private final RSAKey key;
    private final boolean googleEnabled;
    private final String publicUrl;
    public AuthController(AuthService auth, GoogleAccountService google, AuthCodeService codes, RSAKey key,
            @Value("${auth.google.enabled}") boolean googleEnabled, @Value("${auth.public-url}") String publicUrl) {
        this.auth = auth; this.google = google; this.codes = codes; this.key = key;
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

    private void requireGoogle() {
        if (!googleEnabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình đăng nhập Google.");
    }
    private ResponseEntity<AuthDtos.Tokens> tokens(AuthDtos.Tokens tokens) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tokens);
    }
}
