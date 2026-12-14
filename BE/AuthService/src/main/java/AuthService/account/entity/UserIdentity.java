package AuthService.account.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "user_identities")
public class UserIdentity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private long userId;
    @Column(nullable = false, length = 30)
    private String provider = "GOOGLE";
    @Column(name = "provider_subject", nullable = false, length = 255)
    private String providerSubject;
    @Column(name = "provider_email", nullable = false, length = 254)
    private String providerEmail;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected UserIdentity() {}
    public UserIdentity(long userId, String subject, String email) {
        this.userId = userId;
        this.providerSubject = subject;
        this.providerEmail = email;
    }
    public long getUserId() { return userId; }
}
