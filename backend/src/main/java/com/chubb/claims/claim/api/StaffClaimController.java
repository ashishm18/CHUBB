package com.chubb.claims.claim.api;

import com.chubb.claims.auth.AppUserRepository;
import com.chubb.claims.auth.CurrentUser;
import com.chubb.claims.auth.Role;
import com.chubb.claims.claim.api.ClaimDtos.*;
import com.chubb.claims.claim.app.ClaimQueryService;
import com.chubb.claims.claim.app.ClaimQueryService.StaffFilter;
import com.chubb.claims.claim.domain.ClaimStatus;
import com.chubb.claims.policy.ProductType;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Staff-only list views (secured by URL prefix /api/staff/** in SecurityConfig). */
@RestController
@RequestMapping("/api/staff")
public class StaffClaimController {

    public record HandlerView(UUID id, String displayName, Role role, String team, BigDecimal authorityLimit) { }

    private final ClaimQueryService queries;
    private final AppUserRepository users;

    public StaffClaimController(ClaimQueryService queries, AppUserRepository users) {
        this.queries = queries;
        this.users = users;
    }

    @GetMapping("/claims/queue")
    public PageView<ClaimSummary> queue(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size, CurrentUser me) {
        return queries.queue(me, page, Math.min(size, 100));
    }

    @GetMapping("/claims")
    public PageView<ClaimSummary> search(@RequestParam(required = false) ClaimStatus status,
                                         @RequestParam(required = false) String assignee,
                                         @RequestParam(required = false) String market,
                                         @RequestParam(required = false) ProductType productType,
                                         @RequestParam(defaultValue = "false") boolean overdueOnly,
                                         @RequestParam(defaultValue = "false") boolean openOnly,
                                         @RequestParam(required = false) String claimNumber,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size,
                                         CurrentUser me) {
        return queries.search(me, new StaffFilter(status, assignee, market, productType, overdueOnly, openOnly, claimNumber),
                page, Math.min(size, 100));
    }

    @GetMapping("/handlers")
    public List<HandlerView> handlers() {
        return users.findByRoleInOrderByDisplayName(List.of(Role.HANDLER, Role.MANAGER)).stream()
                .map(u -> new HandlerView(u.getId(), u.getDisplayName(), u.getRole(), u.getTeam(), u.getAuthorityLimit()))
                .toList();
    }
}
