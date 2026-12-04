package AuthService.api;

import AuthService.user.Role;
import AuthService.user.UserRepository;
import AuthService.user.UserStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/accounts")
public class InternalAccountController {
    private final UserRepository users;

    public InternalAccountController(UserRepository users) {
        this.users = users;
    }

    @GetMapping("/{id}/bookable")
    public boolean canBook(@PathVariable long id) {
        return users.findById(id).filter(user -> user.getRole() == Role.CLIENT && user.getStatus() == UserStatus.ACTIVE)
                .isPresent();
    }

    @GetMapping("/count")
    public long count() {
        return users.count();
    }
}
