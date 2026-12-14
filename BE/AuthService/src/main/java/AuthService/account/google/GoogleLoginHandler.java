package AuthService.account.google;

import AuthService.account.service.GoogleAccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class GoogleLoginHandler implements AuthenticationSuccessHandler {
    private final GoogleAccountService accounts;
    private final URI callback;
    public GoogleLoginHandler(GoogleAccountService accounts, @Value("${auth.frontend-callback-url}") String callback) {
        this.accounts = accounts;
        this.callback = URI.create(callback);
        if (this.callback.getHost() == null || this.callback.getRawQuery() != null || this.callback.getFragment() != null
                || !("https".equals(this.callback.getScheme()) || ("http".equals(this.callback.getScheme())
                && java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(this.callback.getHost())))) {
            throw new IllegalArgumentException("AUTH_FRONTEND_CALLBACK_URL phải là HTTPS hoặc HTTP loopback, không có query/fragment.");
        }
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException {
        var session = request.getSession(false);
        var context = session == null ? null : (GoogleLoginContext) session.getAttribute(GoogleLoginContext.SESSION_ATTRIBUTE);
        try {
            if (context == null || !(authentication.getPrincipal() instanceof OidcUser oidc)) {
                redirect(response, "error", "invalid_login_context"); return;
            }
            String code = accounts.finish(oidc.getIdToken(), context.linkUserId(), context.codeChallenge());
            // Chỉ mã một lần có PKCE đi qua URL. JWT/refresh token được trả khi BFF POST exchange.
            redirect(response, "code", code);
        } catch (ResponseStatusException failure) {
            redirect(response, "error", failure.getStatusCode().value() == 409 ? failure.getReason() : "account_unavailable");
        } catch (DataIntegrityViolationException concurrentIdentity) {
            redirect(response, "error", "account_conflict");
        } finally {
            clearSession(request);
        }
    }

    public void failure(HttpServletRequest request, HttpServletResponse response) throws IOException {
        clearSession(request);
        redirect(response, "error", "google_login_failed");
    }
    private void redirect(HttpServletResponse response, String name, String value) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.sendRedirect(UriComponentsBuilder.fromUri(callback).queryParam(name, value).build().encode().toUriString());
    }
    private void clearSession(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) session.invalidate();
    }
}
