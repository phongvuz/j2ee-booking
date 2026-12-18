package AuthService.account.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String username;
    @Column(length = 254)
    private String email;
    @Column(name = "full_name", length = 150)
    private String fullName;
    @Column(name = "password_hash", length = 255)
    private String passwordHash;
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private Role role;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;
    @Column(name = "token_version", nullable = false)
    private long tokenVersion;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected User() {}

    public User(String username, String email, String fullName, String passwordHash, Role role) {
        this.username = username;
        this.email = email;
        this.fullName = fullName;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    public void verifyEmail() { emailVerified = true; }
    public void invalidateTokens() { tokenVersion++; }
    public void changeRole(Role role) {
        this.role = role;
        invalidateTokens();
    }
    public void changeStatus(UserStatus status) {
        this.status = status;
        invalidateTokens();
    }
    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isEmailVerified() { return emailVerified; }
    public Role getRole() { return role; }
    public UserStatus getStatus() { return status; }
    public long getTokenVersion() { return tokenVersion; }
    public Instant getCreatedAt() { return createdAt; }
}
