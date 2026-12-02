package com.chubb.claims.claim.app;

import com.chubb.claims.auth.AppUser;
import com.chubb.claims.auth.AppUserRepository;
import com.chubb.claims.auth.CurrentUser;
import com.chubb.claims.claim.api.ClaimDtos.*;
import com.chubb.claims.claim.domain.*;
import com.chubb.claims.common.NotFoundException;
import com.chubb.claims.policy.Policy;
import com.chubb.claims.policy.PolicyRepository;
import com.chubb.claims.policy.ProductType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Read side for claim screens. Reads the claim table directly (strongly consistent) because a
 * handler acting on a claim must see its current state, not an eventually-consistent copy.
 */
@Service
@Transactional(readOnly = true)
public class ClaimQueryService {

    public record StaffFilter(ClaimStatus status, String assignee, String market, ProductType productType,
                              boolean overdueOnly, boolean openOnly, String claimNumber) { }

    private final ClaimRepository claims;
    private final ClaimActivityRepository activities;
    private final PolicyRepository policies;
    private final AppUserRepository users;
    private final ClaimPermissions permissions;
    private final Clock clock;

    public ClaimQueryService(ClaimRepository claims, ClaimActivityRepository activities, PolicyRepository policies,
                             AppUserRepository users, ClaimPermissions permissions, Clock clock) {
        this.claims = claims;
        this.activities = activities;
        this.policies = policies;
        this.users = users;
        this.permissions = permissions;
        this.clock = clock;
    }

    public List<ClaimSummary> myClaims(CurrentUser me) {
        List<Claim> list = claims.findByClaimantIdOrderBySubmittedAtDesc(me.id());
        return summaries(list, me);
    }

    public ClaimDetail detail(UUID id, CurrentUser me) {
        Claim c = claims.findById(id)
                .filter(x -> me.isStaff() || x.getClaimantId().equals(me.id()))
                .orElseThrow(() -> new NotFoundException("Claim not found"));
        Policy p = policies.findById(c.getPolicyId()).orElseThrow();
        List<ClaimActivity> acts = me.isStaff()
                ? activities.findByClaimIdOrderByCreatedAtAsc(id)
                : activities.findByClaimIdAndInternalFalseOrderByCreatedAtAsc(id);
        return new ClaimDetail(
                summaries(List.of(c), me).get(0),
                c.getIncidentLocation(), c.getDescription(), c.getDecisionReason(), c.getPaidAmount(),
                c.getPaymentReference(), c.getClosedAt(),
                new PolicySnapshot(p.getPolicyNumber(), p.getInsuredItem(), p.getCoverageLimit(), p.getExcess()),
                acts.stream().map(a -> new ActivityView(a.getId(), a.getType(), a.getActorName(), a.getMessage(),
                        a.isInternal(), a.getCreatedAt())).toList(),
                permissions.allowedActions(c, me),
                c.getVersion());
    }

    /** Unassigned SUBMITTED claims, earliest SLA first: "what should I pick up next?" */
    public PageView<ClaimSummary> queue(CurrentUser me, int page, int size) {
        Page<Claim> result = claims.findByStatusAndAssignedHandlerIdIsNullOrderBySlaDueAtAsc(
                ClaimStatus.SUBMITTED, PageRequest.of(page, size));
        return page(result, me);
    }

    public PageView<ClaimSummary> search(CurrentUser me, StaffFilter f, int page, int size) {
        Specification<Claim> spec = Specification.where(null);
        if (f.status() != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("status"), f.status()));
        if (f.openOnly()) spec = spec.and((r, q, cb) -> r.get("status").in(ClaimStatus.OPEN));
        if (f.market() != null && !f.market().isBlank()) spec = spec.and((r, q, cb) -> cb.equal(r.get("market"), f.market()));
        if (f.productType() != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("productType"), f.productType()));
        if (f.claimNumber() != null && !f.claimNumber().isBlank()) {
            String like = "%" + f.claimNumber().trim().toUpperCase() + "%";
            spec = spec.and((r, q, cb) -> cb.like(cb.upper(r.get("claimNumber")), like));
        }
        if (f.overdueOnly()) {
            Instant now = clock.instant();
            spec = spec.and((r, q, cb) -> cb.and(r.get("status").in(ClaimStatus.OPEN), cb.lessThan(r.get("slaDueAt"), now)));
        }
        if ("me".equalsIgnoreCase(f.assignee())) {
            spec = spec.and((r, q, cb) -> cb.equal(r.get("assignedHandlerId"), me.id()));
        } else if ("unassigned".equalsIgnoreCase(f.assignee())) {
            spec = spec.and((r, q, cb) -> cb.isNull(r.get("assignedHandlerId")));
        } else if (f.assignee() != null && !f.assignee().isBlank()) {
            UUID handler = UUID.fromString(f.assignee());
            spec = spec.and((r, q, cb) -> cb.equal(r.get("assignedHandlerId"), handler));
        }
        Page<Claim> result = claims.findAll(spec, PageRequest.of(page, size, Sort.by("slaDueAt").ascending()));
        return page(result, me);
    }

    private PageView<ClaimSummary> page(Page<Claim> p, CurrentUser me) {
        return new PageView<>(summaries(p.getContent(), me), p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }

    /** Batch-loads user names to avoid N+1 lookups. */
    private List<ClaimSummary> summaries(List<Claim> list, CurrentUser me) {
        Set<UUID> ids = new HashSet<>();
        list.forEach(c -> { ids.add(c.getClaimantId()); if (c.getAssignedHandlerId() != null) ids.add(c.getAssignedHandlerId()); });
        Map<UUID, String> names = users.findAllById(ids).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getDisplayName, (a, b) -> a));
        Instant now = clock.instant();
        return list.stream().map(c -> new ClaimSummary(
                c.getId(), c.getClaimNumber(), c.getStatus(), c.getProductType(), c.getMarket(), c.getCurrency(),
                c.getIncidentDate(), c.getSubmittedAt(), c.getSlaDueAt(),
                me.isStaff() && c.isOverdue(now),
                c.getEstimatedLoss(),
                me.isStaff() ? c.getReserveAmount() : null,
                c.getApprovedAmount(),
                c.getAssignedHandlerId(),
                c.getAssignedHandlerId() == null ? null : names.get(c.getAssignedHandlerId()),
                names.get(c.getClaimantId()),
                c.getUpdatedAt())).toList();
    }
}
