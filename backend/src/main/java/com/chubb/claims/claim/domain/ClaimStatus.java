package com.chubb.claims.claim.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Claim lifecycle. The allowed transitions are the single source of truth for the workflow:
 *
 * <pre>
 *  SUBMITTED ──assign──▶ UNDER_REVIEW ──approve──▶ APPROVED ──settle──▶ SETTLED
 *      │                   │   ▲    └──reject───▶ REJECTED
 *      │        requestInfo│   │infoProvided
 *      │                   ▼   │
 *      │               AWAITING_INFO
 *      └────────── withdraw (from any open state) ──▶ WITHDRAWN
 * </pre>
 */
public enum ClaimStatus {
    SUBMITTED, UNDER_REVIEW, AWAITING_INFO, APPROVED, REJECTED, SETTLED, WITHDRAWN;

    public static final Set<ClaimStatus> OPEN = EnumSet.of(SUBMITTED, UNDER_REVIEW, AWAITING_INFO);
    public static final Set<ClaimStatus> CLOSED = EnumSet.of(REJECTED, SETTLED, WITHDRAWN);

    public Set<ClaimStatus> allowedNext() {
        return switch (this) {
            case SUBMITTED -> EnumSet.of(UNDER_REVIEW, WITHDRAWN);
            case UNDER_REVIEW -> EnumSet.of(AWAITING_INFO, APPROVED, REJECTED, WITHDRAWN);
            case AWAITING_INFO -> EnumSet.of(UNDER_REVIEW, WITHDRAWN);
            case APPROVED -> EnumSet.of(SETTLED);
            case REJECTED, SETTLED, WITHDRAWN -> EnumSet.noneOf(ClaimStatus.class);
        };
    }

    public boolean canTransitionTo(ClaimStatus target) { return allowedNext().contains(target); }

    /** Still being worked: carries a case reserve. */
    public boolean isOpen() { return OPEN.contains(this); }

    public boolean isClosed() { return CLOSED.contains(this); }
}
