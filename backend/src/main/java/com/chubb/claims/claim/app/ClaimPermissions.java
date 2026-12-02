package com.chubb.claims.claim.app;

import com.chubb.claims.auth.CurrentUser;
import com.chubb.claims.auth.Role;
import com.chubb.claims.claim.domain.Claim;
import com.chubb.claims.claim.domain.ClaimStatus;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * Single place that answers "may this user do X to this claim?".
 *
 * Two separate questions:
 *  - permitted:  role / ownership (violations -> 403)
 *  - applicable: does the claim's current status allow it (violations -> 422, enforced by the aggregate)
 *
 * {@link #allowedActions} combines both and is sent to the UI, so the Angular app renders buttons
 * from server-side rules instead of re-implementing the workflow.
 */
@Component
public class ClaimPermissions {

    public boolean isPermitted(ClaimAction action, Claim claim, CurrentUser me) {
        boolean owner = claim.getClaimantId().equals(me.id());
        boolean assignee = me.id().equals(claim.getAssignedHandlerId());
        boolean manager = me.role() == Role.MANAGER;
        return switch (action) {
            case PROVIDE_INFO, WITHDRAW -> owner && me.role() == Role.CLAIMANT;
            case ASSIGN_TO_ME -> me.isStaff() && (claim.getAssignedHandlerId() == null || manager);
            case REASSIGN -> manager;
            case ADD_NOTE -> me.isStaff();
            case REQUEST_INFO, UPDATE_RESERVE, APPROVE, REJECT, SETTLE -> me.isStaff() && (assignee || manager);
        };
    }

    public boolean isApplicable(ClaimAction action, Claim claim) {
        ClaimStatus s = claim.getStatus();
        return switch (action) {
            case ASSIGN_TO_ME, REASSIGN, UPDATE_RESERVE -> s.isOpen();
            case ADD_NOTE -> true;
            case REQUEST_INFO -> s.canTransitionTo(ClaimStatus.AWAITING_INFO);
            case PROVIDE_INFO -> s == ClaimStatus.AWAITING_INFO;
            case APPROVE -> s.canTransitionTo(ClaimStatus.APPROVED);
            case REJECT -> s.canTransitionTo(ClaimStatus.REJECTED);
            case SETTLE -> s.canTransitionTo(ClaimStatus.SETTLED);
            case WITHDRAW -> s.canTransitionTo(ClaimStatus.WITHDRAWN);
        };
    }

    public Set<ClaimAction> allowedActions(Claim claim, CurrentUser me) {
        Set<ClaimAction> allowed = EnumSet.noneOf(ClaimAction.class);
        for (ClaimAction a : ClaimAction.values()) {
            if (isPermitted(a, claim, me) && isApplicable(a, claim)) {
                allowed.add(a);
            }
        }
        // Picking up a claim you already own is a no-op; don't offer it.
        if (me.id().equals(claim.getAssignedHandlerId())) {
            allowed.remove(ClaimAction.ASSIGN_TO_ME);
        }
        return allowed;
    }
}
