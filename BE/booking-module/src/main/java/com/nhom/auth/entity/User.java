package com.nhom.booking.auth.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash")
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;

    @OneToMany(
            mappedBy = "user",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<OAuthIdentity> oauthIdentities = new ArrayList<>();

    public void addOAuthIdentity(OAuthIdentity identity) {
        oauthIdentities.add(identity);
        identity.setUser(this);
    }

    public void removeOAuthIdentity(OAuthIdentity identity) {
        oauthIdentities.remove(identity);
        identity.setUser(null);
    }
}