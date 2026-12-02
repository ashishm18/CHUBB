package com.chubb.claims.claim.app;

import com.chubb.claims.auth.AppUser;
import com.chubb.claims.auth.AppUserRepository;
import com.chubb.claims.auth.CurrentUser;
import com.chubb.claims.auth.Role;
import com.chubb.claims.claim.api.ClaimDtos.*;
import com.chubb.claims.claim.domain.*;
import com.chubb.claims.common.BusinessRuleException;
import com.chubb.claims.common.ForbiddenActionException;
import com.chubb.claims.common.NotFoundException;
import com.chubb.claims.events.ClaimEventRecorder;
import com.chubb.claims.events.ClaimEventType;
import com.chubb.claims.policy.Policy;
import com.chubb.claims.policy.PolicyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Write side. Every command is one transaction that:
 *   1. loads the claim and checks the caller is permitted (403),
 *   2. calls the aggregate, which enforces the state machine (422),
 *   3. appends a timeline activity,
 *   4. records a domain event in the outbox (same transaction).
 * Concurrent edits are caught by the @Version column (409).
 */
@Service
@Transactional
public class ClaimCommandService {

    private final ClaimRepository claims;
    private final ClaimActivityRepository activities;
    private final PolicyRepository policies;
    private final AppUserRepository users;
    private final ClaimPermissions permissions;
    private final ClaimEventRecorder events;
    private final Clock clock;

    public ClaimCommandService(ClaimRepository claims, ClaimActivityRepository activities, PolicyRepository policies,
                               AppUserRepository users, ClaimPermissions permissions, ClaimEventRecorder events, Clock clock) {
        this.claims = claims;
        this.activities = activities;
        this.policies = policies;
        this.users = users;
        this.permissions = permissions;
        this.events = events;
        this.clock = clock;
    }

    public Claim submit(CurrentUser me, SubmitClaimRequest req) {
        if (me.role() != Role.CLAIMANT) {
            throw new ForbiddenActionException("Only claimants can lodge claims");
        }
        Policy policy = policies.findById(req.policyId())
                .filter(p -> p.getHolderId().equals(me.id()))     // never reveal other people's policies
                .orElseThrow(() -> new NotFoundException("Policy not found"));
        Instant now = clock.instant();
        if (req.incidentDate().isAfter(LocalDate.ofInstant(now, ZoneOffset.UTC))) {
            throw new BusinessRuleException("INCIDENT_IN_FUTURE", "Incident date cannot be in the future");
        }
        if (!policy.covers(req.incidentDate())) {
            throw new BusinessRuleException("OUTSIDE_POLICY_PERIOD", "Incident date is outside the policy period");
        }
        String number = "CLM-%s-%d-%06d".formatted(policy.getMarket(), LocalDate.ofInstant(now, ZoneOffset.UTC).getYear(),
                claims.nextClaimSequence());
        Claim claim = Claim.submit(number, policy, me.id(), req.incidentDate(), req.incidentLocation().trim(),
                req.description().trim(), req.estimatedLoss(), now);
        claims.save(claim);
        log(claim, ActivityType.SUBMITTED, me, "Claim lodged", false);
        events.record(claim, ClaimEventType.CLAIM_SUBMITTED, null, me.id(), null);
        return claim;
    }

    public Claim assign(UUID claimId, CurrentUser me, UUID targetHandlerId) {
        Claim claim = load(claimId);
        UUID target = targetHandlerId == null ? me.id() : targetHandlerId;
        boolean self = target.equals(me.id());
        require(self ? ClaimAction.ASSIGN_TO_ME : ClaimAction.REASSIGN, claim, me);
        AppUser handler = users.findById(target)
                .filter(u -> u.getRole().isStaff())
                .orElseThrow(() -> new BusinessRuleException("INVALID_HANDLER", "Target user is not a claims officer"));
        ClaimStatus previous = claim.getStatus();
        claim.assignTo(handler.getId(), clock.instant());
        log(claim, ActivityType.ASSIGNED, me, "Assigned to " + handler.getDisplayName(), false);
        events.record(claim, ClaimEventType.CLAIM_ASSIGNED, previous, me.id(), null);
        return claim;
    }

    public Claim requestInformation(UUID claimId, CurrentUser me, String question) {
        Claim claim = load(claimId);
        require(ClaimAction.REQUEST_INFO, claim, me);
        ClaimStatus previous = claim.getStatus();
        claim.requestInformation(clock.instant());
        log(claim, ActivityType.INFO_REQUESTED, me, question, false);
        events.record(claim, ClaimEventType.CLAIM_INFO_REQUESTED, previous, me.id(), question);
        return claim;
    }

    public Claim provideInformation(UUID claimId, CurrentUser me, String answer) {
        Claim claim = loadVisibleTo(claimId, me);
        require(ClaimAction.PROVIDE_INFO, claim, me);
        ClaimStatus previous = claim.getStatus();
        claim.informationProvided(clock.instant());
        log(claim, ActivityType.INFO_PROVIDED, me, answer, false);
        events.record(claim, ClaimEventType.CLAIM_INFO_PROVIDED, previous, me.id(), null);
        return claim;
    }

    public Claim addNote(UUID claimId, CurrentUser me, String text, boolean internal) {
        Claim claim = load(claimId);
        require(ClaimAction.ADD_NOTE, claim, me);
        log(claim, ActivityType.NOTE, me, text, internal);
        return claim;   // notes don't change claim state -> no domain event
    }

    public Claim changeReserve(UUID claimId, CurrentUser me, BigDecimal amount, String reason) {
        Claim claim = load(claimId);
        require(ClaimAction.UPDATE_RESERVE, claim, me);
        Policy policy = policyOf(claim);
        BigDecimal old = claim.getReserveAmount();
        ClaimStatus previous = claim.getStatus();
        claim.changeReserve(amount, policy.getCoverageLimit(), clock.instant());
        String msg = "Reserve %s -> %s%s".formatted(old, amount, reason == null || reason.isBlank() ? "" : ": " + reason);
        log(claim, ActivityType.RESERVE_CHANGED, me, msg, true);   // reserves are internal information
        events.record(claim, ClaimEventType.CLAIM_RESERVE_CHANGED, previous, me.id(), null);
        return claim;
    }

    public Claim approve(UUID claimId, CurrentUser me, BigDecimal amount, String reason) {
        Claim claim = load(claimId);
        require(ClaimAction.APPROVE, claim, me);
        AppUser approver = users.findById(me.id()).orElseThrow();
        if (approver.getAuthorityLimit() != null && amount.compareTo(approver.getAuthorityLimit()) > 0) {
            throw new ForbiddenActionException("Amount exceeds your approval authority of %s %s - refer to a manager"
                    .formatted(claim.getCurrency(), approver.getAuthorityLimit()));
        }
        ClaimStatus previous = claim.getStatus();
        claim.approve(amount, policyOf(claim).getCoverageLimit(), reason, clock.instant());
        log(claim, ActivityType.APPROVED, me, "Approved " + claim.getCurrency() + " " + amount
                + (reason == null || reason.isBlank() ? "" : " - " + reason), false);
        events.record(claim, ClaimEventType.CLAIM_APPROVED, previous, me.id(), reason);
        return claim;
    }

    public Claim reject(UUID claimId, CurrentUser me, String reason) {
        Claim claim = load(claimId);
        require(ClaimAction.REJECT, claim, me);
        ClaimStatus previous = claim.getStatus();
        claim.reject(reason, clock.instant());
        log(claim, ActivityType.REJECTED, me, reason, false);
        events.record(claim, ClaimEventType.CLAIM_REJECTED, previous, me.id(), reason);
        return claim;
    }

    public Claim settle(UUID claimId, CurrentUser me, String paymentReference) {
        Claim claim = load(claimId);
        require(ClaimAction.SETTLE, claim, me);
        ClaimStatus previous = claim.getStatus();
        claim.settle(paymentReference, clock.instant());
        log(claim, ActivityType.SETTLED, me, "Payment issued, ref " + paymentReference, false);
        events.record(claim, ClaimEventType.CLAIM_SETTLED, previous, me.id(), null);
        return claim;
    }

    public Claim withdraw(UUID claimId, CurrentUser me, String reason) {
        Claim claim = loadVisibleTo(claimId, me);
        require(ClaimAction.WITHDRAW, claim, me);
        ClaimStatus previous = claim.getStatus();
        claim.withdraw(reason, clock.instant());
        log(claim, ActivityType.WITHDRAWN, me, reason, false);
        events.record(claim, ClaimEventType.CLAIM_WITHDRAWN, previous, me.id(), reason);
        return claim;
    }

    // ---------- helpers ----------

    private Claim load(UUID id) {
        return claims.findById(id).orElseThrow(() -> new NotFoundException("Claim not found"));
    }

    /** Claimants get 404 (not 403) for other people's claims, so claim ids can't be probed. */
    private Claim loadVisibleTo(UUID id, CurrentUser me) {
        Claim c = load(id);
        if (!me.isStaff() && !c.getClaimantId().equals(me.id())) {
            throw new NotFoundException("Claim not found");
        }
        return c;
    }

    private void require(ClaimAction action, Claim claim, CurrentUser me) {
        if (!permissions.isPermitted(action, claim, me)) {
            if (!me.isStaff() && !claim.getClaimantId().equals(me.id())) {
                throw new NotFoundException("Claim not found");
            }
            throw new ForbiddenActionException("You are not permitted to " + action.name().toLowerCase().replace('_', ' ')
                    + " on this claim");
        }
    }

    private Policy policyOf(Claim claim) {
        return policies.findById(claim.getPolicyId()).orElseThrow();
    }

    private void log(Claim claim, ActivityType type, CurrentUser me, String message, boolean internal) {
        activities.save(new ClaimActivity(claim.getId(), type, me.id(), me.displayName(), message, internal, clock.instant()));
    }
}
