package com.chubb.claims.workload;

import com.chubb.claims.auth.AppUser;
import com.chubb.claims.auth.AppUserRepository;
import com.chubb.claims.auth.Role;
import com.chubb.claims.claim.domain.Claim;
import com.chubb.claims.claim.domain.ClaimRepository;
import com.chubb.claims.claim.domain.ClaimStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Team workload and performance for claims officers and managers.
 *
 * Computed on request from the claim table: correct and simple at this scale (hundreds to low
 * thousands of open claims). At larger scale this becomes an event-built projection like exposure,
 * or SQL aggregates - noted in the docs as a known trade-off.
 */
@RestController
@RequestMapping("/api/staff/workload")
public class WorkloadController {

    public record HandlerWorkload(UUID handlerId, String name, Role role, String team,
                                  long open, long underReview, long awaitingInfo, long approvedAwaitingPayment,
                                  long overdue, Double oldestOpenDays,
                                  long closedLast30Days, Double avgCycleDays, Double approvalRate) { }

    public record TeamWorkload(Instant generatedAt, long unassigned, long unassignedOverdue,
                               long totalOpen, long totalOverdue, List<HandlerWorkload> handlers) { }

    private final ClaimRepository claims;
    private final AppUserRepository users;
    private final Clock clock;

    public WorkloadController(ClaimRepository claims, AppUserRepository users, Clock clock) {
        this.claims = claims;
        this.users = users;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public TeamWorkload workload() {
        Instant now = clock.instant();
        List<Claim> active = claims.findByStatusIn(EnumSet.of(ClaimStatus.SUBMITTED, ClaimStatus.UNDER_REVIEW,
                ClaimStatus.AWAITING_INFO, ClaimStatus.APPROVED));
        List<Claim> recentlyClosed = claims.findByClosedAtAfter(now.minus(Duration.ofDays(30)));

        Map<UUID, List<Claim>> activeByHandler = active.stream().filter(c -> c.getAssignedHandlerId() != null)
                .collect(Collectors.groupingBy(Claim::getAssignedHandlerId));
        Map<UUID, List<Claim>> closedByHandler = recentlyClosed.stream().filter(c -> c.getAssignedHandlerId() != null)
                .collect(Collectors.groupingBy(Claim::getAssignedHandlerId));

        List<HandlerWorkload> rows = users.findByRoleInOrderByDisplayName(List.of(Role.HANDLER, Role.MANAGER)).stream()
                .map(u -> row(u, activeByHandler.getOrDefault(u.getId(), List.of()),
                        closedByHandler.getOrDefault(u.getId(), List.of()), now))
                .toList();

        List<Claim> unassigned = active.stream().filter(c -> c.getAssignedHandlerId() == null).toList();
        return new TeamWorkload(now,
                unassigned.size(),
                unassigned.stream().filter(c -> c.isOverdue(now)).count(),
                active.stream().filter(c -> c.getStatus().isOpen()).count(),
                active.stream().filter(c -> c.isOverdue(now)).count(),
                rows);
    }

    private HandlerWorkload row(AppUser u, List<Claim> active, List<Claim> closed, Instant now) {
        long underReview = count(active, ClaimStatus.UNDER_REVIEW);
        long awaiting = count(active, ClaimStatus.AWAITING_INFO);
        long approved = count(active, ClaimStatus.APPROVED);
        long open = active.stream().filter(c -> c.getStatus().isOpen()).count();
        long overdue = active.stream().filter(c -> c.isOverdue(now)).count();
        Double oldest = active.stream().filter(c -> c.getStatus().isOpen())
                .map(c -> days(c.getSubmittedAt(), now)).max(Double::compare).orElse(null);

        Double avgCycle = closed.isEmpty() ? null : round(closed.stream()
                .mapToDouble(c -> days(c.getSubmittedAt(), c.getClosedAt())).average().orElse(0));
        long decided = closed.stream().filter(c -> c.getStatus() != ClaimStatus.WITHDRAWN).count();
        long paid = closed.stream().filter(c -> c.getStatus() == ClaimStatus.SETTLED).count();
        Double approvalRate = decided == 0 ? null : round((double) paid / decided);

        return new HandlerWorkload(u.getId(), u.getDisplayName(), u.getRole(), u.getTeam(),
                open, underReview, awaiting, approved, overdue, oldest == null ? null : round(oldest),
                closed.size(), avgCycle, approvalRate);
    }

    private static long count(List<Claim> list, ClaimStatus s) {
        return list.stream().filter(c -> c.getStatus() == s).count();
    }

    private static double days(Instant from, Instant to) {
        return Duration.between(from, to).toMinutes() / (60.0 * 24);
    }

    private static Double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
