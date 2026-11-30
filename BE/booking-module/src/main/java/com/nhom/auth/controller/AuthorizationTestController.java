
package com.nhom.booking.auth.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AuthorizationTestController {

    // ADMIN only
    @GetMapping("/admin/dashboard")
    public String adminDashboard() {
        return "Welcome ADMIN";
    }

    // ADMIN and AUTHENTICATED
    @GetMapping("/user/profile")
    public String userProfile() {
        return "Welcome authenticated user";
    }

    // ADMIN, AUTHENTICATED and PUBLIC
    @GetMapping("/account/info")
    public String accountInfo() {
        return "Account information";
    }

    // Public endpoint - no login required
    @GetMapping("/trips")
    public String publicTrips() {
        return "Public trip listing";
    }
}
