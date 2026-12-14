package AuthService.account.repository;

import AuthService.account.entity.UserIdentity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserIdentityRepository extends JpaRepository<UserIdentity, Long> {
    Optional<UserIdentity> findByProviderAndProviderSubject(String provider, String subject);
    boolean existsByUserIdAndProvider(long userId, String provider);
}
