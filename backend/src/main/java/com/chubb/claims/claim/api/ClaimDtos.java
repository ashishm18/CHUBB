package com.chubb.claims.claim.api;

import com.chubb.claims.claim.app.ClaimAction;
import com.chubb.claims.claim.domain.ActivityType;
import com.chubb.claims.claim.domain.ClaimStatus;
import com.chubb.claims.policy.ProductType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** API contract (request and response shapes). Published via OpenAPI at /v3/api-docs. */
public final class ClaimDtos {
    private ClaimDtos() { }

    // ---------- Requests ----------
    public record SubmitClaimRequest(
            @NotNull UUID policyId,
            @NotNull @PastOrPresent LocalDate incidentDate,
            @NotBlank @Size(max = 300) String incidentLocation,
            @NotBlank @Size(min = 10, max = 4000) String description,
            @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal estimatedLoss) { }

    public record MessageRequest(@NotBlank @Size(max = 2000) String message) { }

    public record NoteRequest(@NotBlank @Size(max = 2000) String message, boolean internal) { }

    /** handlerId null = assign to me. */
    public record AssignRequest(UUID handlerId) { }

    public record AmountRequest(@NotNull @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal amount,
                                @Size(max = 2000) String reason) { }

    public record SettleRequest(@NotBlank @Size(max = 100) String paymentReference) { }

    // ---------- Responses ----------
    public record ClaimSummary(
            UUID id, String claimNumber, ClaimStatus status, ProductType productType, String market, String currency,
            LocalDate incidentDate, Instant submittedAt, Instant slaDueAt, boolean overdue,
            BigDecimal estimatedLoss,
            BigDecimal reserveAmount,     // staff only; null for claimants
            BigDecimal approvedAmount,
            UUID assignedHandlerId, String assignedHandlerName, String claimantName, Instant updatedAt) { }

    public record PolicySnapshot(String policyNumber, String insuredItem, BigDecimal coverageLimit, BigDecimal excess) { }

    public record ActivityView(UUID id, ActivityType type, String actorName, String message, boolean internal, Instant createdAt) { }

    public record ClaimDetail(
            ClaimSummary summary, String incidentLocation, String description,
            String decisionReason, BigDecimal paidAmount, String paymentReference, Instant closedAt,
            PolicySnapshot policy, List<ActivityView> activities, Set<ClaimAction> allowedActions,
            long version) { }

    public record PageView<T>(List<T> items, int page, int size, long totalItems, int totalPages) { }
}
