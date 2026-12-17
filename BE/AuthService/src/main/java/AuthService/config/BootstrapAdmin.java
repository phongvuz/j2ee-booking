package AuthService.config;

import AuthService.account.entity.Role;
import AuthService.account.entity.User;
import AuthService.account.repository.UserRepository;
import AuthService.account.service.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BootstrapAdmin implements ApplicationRunner {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final String username;
    private final String password;
    private final String email;
    public BootstrapAdmin(UserRepository users, PasswordEncoder passwords,
            @Value("${auth.bootstrap.username}") String username, @Value("${auth.bootstrap.password}") String password,
            @Value("${auth.bootstrap.email}") String email) {
        this.users = users; this.passwords = passwords; this.username = username; this.password = password; this.email = email;
    }
    @Override @Transactional
    public void run(ApplicationArguments arguments) {
        if (username.isBlank() && password.isBlank()) return;
        if (!username.matches("[A-Za-z0-9][A-Za-z0-9._-]{2,49}")) throw new IllegalArgumentException("AUTH_ADMIN_USERNAME không hợp lệ.");
        AuthService.validatePassword(password);
        var existing = users.findByUsernameIgnoreCase(username);
        if (existing.isPresent()) {
            if (existing.get().getRole() != Role.ADMIN) throw new IllegalStateException("Tên bootstrap đã được một tài khoản CLIENT sử dụng.");
            return; // Không ghi đè mật khẩu hoặc quyền của tài khoản đã có.
        }
        users.saveAndFlush(new User(username, email.isBlank() ? null : email.strip().toLowerCase(java.util.Locale.ROOT),
                "Quản trị hệ thống", passwords.encode(password), Role.ADMIN));
    }
}
