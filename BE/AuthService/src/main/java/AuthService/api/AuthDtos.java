package AuthService.api;

import AuthService.user.Role;
import AuthService.user.User;
import AuthService.user.UserStatus;
import jakarta.validation.constraints.*;
import java.time.Instant;

/** DTO được trả qua HTTP. Entity User và passwordHash không được trả cho client. */
public final class AuthDtos {
    private AuthDtos() {}

    public record Register(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]{2,49}") String username,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Size(min = 12, max = 72) String password) {
        public Register {
            username = username == null ? null : username.strip();
            email = email == null ? null : email.strip().toLowerCase(java.util.Locale.ROOT);
            fullName = fullName == null ? null : fullName.strip();
        }
    }
    public record Login(@NotBlank @Size(max = 254) String username, @NotBlank @Size(max = 72) String password) {}
    public record RoleChange(@NotNull Role role) {}
    public record Refresh(@NotBlank @Size(max = 128) String refreshToken) {}
    public record Exchange(@NotBlank @Size(max = 128) String code,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9._~-]{43,128}") String codeVerifier) {}
    public record LinkStart(@NotBlank @Size(max = 72) String password,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String codeChallenge) {}
    public record Tokens(String accessToken, String tokenType, long expiresIn, String refreshToken, Profile user) {}
    public record Profile(long id, String username, String email, String fullName, Role role,
            UserStatus status, boolean emailVerified, boolean passwordLoginEnabled, boolean googleLinked, Instant createdAt) {
        public static Profile from(User user, boolean googleLinked) {
            return new Profile(user.getId(), user.getUsername(), user.getEmail(), user.getFullName(), user.getRole(),
                    user.getStatus(), user.isEmailVerified(), user.getPasswordHash() != null, googleLinked, user.getCreatedAt());
        }
    }
}
