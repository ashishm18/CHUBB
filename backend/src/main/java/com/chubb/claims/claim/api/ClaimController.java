package com.chubb.claims.claim.api;

import com.chubb.claims.auth.CurrentUser;
import com.chubb.claims.claim.api.ClaimDtos.*;
import com.chubb.claims.claim.app.ClaimCommandService;
import com.chubb.claims.claim.app.ClaimQueryService;
import com.chubb.claims.claim.domain.Claim;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * Claim endpoints shared by both audiences. Authorisation is per-claim (ownership, assignment,
 * role) and lives in the service layer, not in URL patterns.
 *
 * Commands are task-based (POST /claims/{id}/approve) rather than PATCH status=APPROVED:
 * each maps to one domain operation with its own validation, permission and event.
 * Every command returns the updated ClaimDetail so the UI can re-render without a second call.
 */
@RestController
@RequestMapping("/api/claims")
public class ClaimController {
    private final ClaimCommandService commands;
    private final ClaimQueryService queries;

    public ClaimController(ClaimCommandService commands, ClaimQueryService queries) {
        this.commands = commands;
        this.queries = queries;
    }

    // ---------- claimant ----------
    @PostMapping
    public ResponseEntity<ClaimDetail> submit(@Valid @RequestBody SubmitClaimRequest req, CurrentUser me) {
        Claim c = commands.submit(me, req);
        return ResponseEntity.created(URI.create("/api/claims/" + c.getId())).body(queries.detail(c.getId(), me));
    }

    @GetMapping("/mine")
    public List<ClaimSummary> mine(CurrentUser me) { return queries.myClaims(me); }

    @PostMapping("/{id}/info-response")
    public ClaimDetail provideInfo(@PathVariable UUID id, @Valid @RequestBody MessageRequest req, CurrentUser me) {
        commands.provideInformation(id, me, req.message());
        return queries.detail(id, me);
    }

    @PostMapping("/{id}/withdraw")
    public ClaimDetail withdraw(@PathVariable UUID id, @Valid @RequestBody MessageRequest req, CurrentUser me) {
        commands.withdraw(id, me, req.message());
        return queries.detail(id, me);
    }

    // ---------- both ----------
    @GetMapping("/{id}")
    public ClaimDetail get(@PathVariable UUID id, CurrentUser me) { return queries.detail(id, me); }

    // ---------- staff ----------
    @PostMapping("/{id}/assign")
    public ClaimDetail assign(@PathVariable UUID id, @RequestBody(required = false) AssignRequest req, CurrentUser me) {
        commands.assign(id, me, req == null ? null : req.handlerId());
        return queries.detail(id, me);
    }

    @PostMapping("/{id}/info-request")
    public ClaimDetail requestInfo(@PathVariable UUID id, @Valid @RequestBody MessageRequest req, CurrentUser me) {
        commands.requestInformation(id, me, req.message());
        return queries.detail(id, me);
    }

    @PostMapping("/{id}/notes")
    public ClaimDetail addNote(@PathVariable UUID id, @Valid @RequestBody NoteRequest req, CurrentUser me) {
        commands.addNote(id, me, req.message(), req.internal());
        return queries.detail(id, me);
    }

    @PutMapping("/{id}/reserve")
    public ClaimDetail reserve(@PathVariable UUID id, @Valid @RequestBody AmountRequest req, CurrentUser me) {
        commands.changeReserve(id, me, req.amount(), req.reason());
        return queries.detail(id, me);
    }

    @PostMapping("/{id}/approve")
    public ClaimDetail approve(@PathVariable UUID id, @Valid @RequestBody AmountRequest req, CurrentUser me) {
        commands.approve(id, me, req.amount(), req.reason());
        return queries.detail(id, me);
    }

    @PostMapping("/{id}/reject")
    public ClaimDetail reject(@PathVariable UUID id, @Valid @RequestBody MessageRequest req, CurrentUser me) {
        commands.reject(id, me, req.message());
        return queries.detail(id, me);
    }

    @PostMapping("/{id}/settle")
    public ClaimDetail settle(@PathVariable UUID id, @Valid @RequestBody SettleRequest req, CurrentUser me) {
        commands.settle(id, me, req.paymentReference());
        return queries.detail(id, me);
    }
}
