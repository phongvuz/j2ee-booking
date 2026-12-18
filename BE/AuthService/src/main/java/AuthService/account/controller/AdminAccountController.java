package AuthService.account.controller;

import AuthService.account.dto.AuthDtos;
import AuthService.account.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/users")
public class AdminAccountController {
    private final AuthService auth;

    public AdminAccountController(AuthService auth) {
        this.auth = auth;
    }

    @GetMapping
    public AuthDtos.AccountPage users(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return auth.listAccounts(jwt, page, size);
    }
    @PatchMapping("/{id}/role")
    public AuthDtos.Profile changeRole(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
            @Valid @RequestBody AuthDtos.RoleChange request) {
        return auth.changeRole(jwt, id, request.role());
    }

    @PatchMapping("/{id}/status")
    public AuthDtos.Profile changeStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
            @Valid @RequestBody AuthDtos.StatusChange request) {
        return auth.changeStatus(jwt, id, request.status());
    }
}
