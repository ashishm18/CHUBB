package com.chubb.claims.auth;

import java.util.UUID;

/**
 * The authenticated caller, resolved from the JWT. Passed explicitly into services
 * so domain code never reaches into SecurityContextHolder.
 */
public record CurrentUser(UUID id, String username, String displayName, Role role) {
    public boolean isStaff() { return role.isStaff(); }
    public boolean isManager() { return role == Role.MANAGER; }
}
