package AuthService.account.controller;

import AuthService.account.service.AuthService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/accounts")
public class InternalAccountController {
    private final AuthService accounts;

    public InternalAccountController(AuthService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/{id}/bookable")
    public boolean canBook(@PathVariable long id) {
        return accounts.canBook(id);
    }

    @GetMapping("/count")
    public long count() {
        return accounts.countAccounts();
    }
}
