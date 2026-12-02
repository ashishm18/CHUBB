package com.chubb.claims.auth;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    private UUID id;
    private String username;
    private String passwordHash;
    private String displayName;
    private String email;
    @Enumerated(EnumType.STRING)
    private Role role;
    private String team;
    private BigDecimal authorityLimit;
    private Instant createdAt;

    protected AppUser() { }

    public AppUser(String username, String passwordHash, String displayName, String email,
                   Role role, String team, BigDecimal authorityLimit, Instant createdAt) {
        this(UUID.randomUUID(), username, passwordHash, displayName, email, role, team, authorityLimit, createdAt);
    }

    public AppUser(UUID id, String username, String passwordHash, String displayName, String email,
                   Role role, String team, BigDecimal authorityLimit, Instant createdAt) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.email = email;
        this.role = role;
        this.team = team;
        this.authorityLimit = authorityLimit;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
    public String getTeam() { return team; }
    public BigDecimal getAuthorityLimit() { return authorityLimit; }
    public Instant getCreatedAt() { return createdAt; }
}
