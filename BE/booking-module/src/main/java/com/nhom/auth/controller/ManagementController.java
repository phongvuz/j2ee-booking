
package com.nhom.booking.auth.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/management")
public class ManagementController {

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminOnly() {
        return "ADMIN access granted";
    }

    @GetMapping("/authenticated")
    @PreAuthorize("hasAnyRole('ADMIN', 'AUTHENTICATED')")
    public String authenticatedUsers() {
        return "Authenticated access granted";
    }
}
