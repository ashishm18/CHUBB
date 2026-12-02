package com.chubb.claims.auth;

public enum Role {
    /** Policyholder reporting and tracking their own claims. */
    CLAIMANT,
    /** Claims officer: picks up, assesses and decides claims within an authority limit. */
    HANDLER,
    /** Team lead: everything a handler can do, plus reassignment and team-wide views. */
    MANAGER;

    public boolean isStaff() { return this != CLAIMANT; }
}
