package com.chubb.claims.claim.domain;

import com.chubb.claims.common.BusinessRuleException;
import com.chubb.claims.policy.Policy;
import com.chubb.claims.policy.ProductType;
import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Aggregate root. All state changes go through the intention-revealing methods below,
 * which enforce the {@link ClaimStatus} state machine. Authorisation (who may call them)
 * lives in the application service, not here.
 */
@Entity
@Table(name = "claim")
public class Claim implements Persistable<UUID> {
    @Id
    private UUID id;
    private String claimNumber;
    private UUID policyId;
    private UUID claimantId;
    private UUID assignedHandlerId;
    @Enumerated(EnumType.STRING)
    private ProductType productType;
    private String market;
    private String currency;
    @Enumerated(EnumType.STRING)
    private ClaimStatus status;
    private LocalDate incidentDate;
    private String incidentLocation;
    private String description;
    private BigDecimal estimatedLoss;
    private BigDecimal reserveAmount;
    private BigDecimal approvedAmount;
    private BigDecimal paidAmount;
    private String decisionReason;
    private String paymentReference;
    private Instant submittedAt;
    private Instant slaDueAt;
    private Instant closedAt;
    private Instant updatedAt;
    /** Business revision: +1 on every state change; carried on events so consumers can drop stale ones. */
    private long revision;
    @Version
    private long version;
    /**
     * The id is assigned by us, not the DB, so Spring Data cannot infer "new" from a null id and
     * would call merge() - returning a different instance and silently dropping later changes made
     * to the original. Persistable tells it explicitly that a freshly submitted claim is new.
     */
    @Transient
    private boolean isNew;

    protected Claim() { }

    public static Claim submit(String claimNumber, Policy policy, UUID claimantId, LocalDate incidentDate,
                               String incidentLocation, String description, BigDecimal estimatedLoss, Instant now) {
        Claim c = new Claim();
        c.id = UUID.randomUUID();
        c.claimNumber = claimNumber;
        c.policyId = policy.getId();
        c.claimantId = claimantId;
        c.productType = policy.getProductType();
        c.market = policy.getMarket();
        c.currency = policy.getCurrency();
        c.status = ClaimStatus.SUBMITTED;
        c.incidentDate = incidentDate;
        c.incidentLocation = incidentLocation;
        c.description = description;
        c.estimatedLoss = estimatedLoss;
        // Initial case reserve: claimant's estimate, capped at the policy limit. Handler refines it on assessment.
        c.reserveAmount = estimatedLoss.min(policy.getCoverageLimit());
        c.submittedAt = now;
        c.slaDueAt = now.plus(policy.getProductType().decisionSla());
        c.updatedAt = now;
        c.revision = 1;
        c.isNew = true;
        return c;
    }

    /** Pick-up (from the queue) or reassignment. First assignment moves the claim into review. */
    public void assignTo(UUID handlerId, Instant now) {
        if (!status.isOpen()) {
            throw new BusinessRuleException("CLAIM_CLOSED", "Only open claims can be assigned");
        }
        this.assignedHandlerId = handlerId;
        if (status == ClaimStatus.SUBMITTED) {
            transitionTo(ClaimStatus.UNDER_REVIEW);
        }
        touch(now);
    }

    public void requestInformation(Instant now) {
        transitionTo(ClaimStatus.AWAITING_INFO);
        touch(now);
    }

    public void informationProvided(Instant now) {
        transitionTo(ClaimStatus.UNDER_REVIEW);
        touch(now);
    }

    public void changeReserve(BigDecimal newReserve, BigDecimal coverageLimit, Instant now) {
        if (!status.isOpen()) {
            throw new BusinessRuleException("CLAIM_NOT_OPEN", "Reserve can only be changed on an open claim");
        }
        if (newReserve.compareTo(coverageLimit) > 0) {
            throw new BusinessRuleException("RESERVE_ABOVE_LIMIT", "Reserve cannot exceed the policy coverage limit");
        }
        this.reserveAmount = newReserve;
        touch(now);
    }

    public void approve(BigDecimal amount, BigDecimal coverageLimit, String reason, Instant now) {
        if (amount.compareTo(coverageLimit) > 0) {
            throw new BusinessRuleException("AMOUNT_ABOVE_LIMIT", "Approved amount cannot exceed the policy coverage limit");
        }
        transitionTo(ClaimStatus.APPROVED);
        this.approvedAmount = amount;
        this.decisionReason = reason;
        touch(now);
    }

    public void reject(String reason, Instant now) {
        transitionTo(ClaimStatus.REJECTED);
        this.decisionReason = reason;
        close(now);
    }

    public void settle(String paymentReference, Instant now) {
        transitionTo(ClaimStatus.SETTLED);
        this.paidAmount = approvedAmount;
        this.paymentReference = paymentReference;
        close(now);
    }

    public void withdraw(String reason, Instant now) {
        transitionTo(ClaimStatus.WITHDRAWN);
        this.decisionReason = reason;
        close(now);
    }

    public boolean isOverdue(Instant now) {
        return status.isOpen() && now.isAfter(slaDueAt);
    }

    private void transitionTo(ClaimStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new BusinessRuleException("INVALID_TRANSITION",
                    "Cannot move claim from " + status + " to " + target);
        }
        this.status = target;
    }

    private void close(Instant now) {
        this.closedAt = now;
        touch(now);
    }

    private void touch(Instant now) {
        this.updatedAt = now;
        this.revision++;
    }

    @Override
    public boolean isNew() { return isNew; }

    @PostPersist
    @PostLoad
    void markNotNew() { this.isNew = false; }

    @Override
    public UUID getId() { return id; }
    public String getClaimNumber() { return claimNumber; }
    public UUID getPolicyId() { return policyId; }
    public UUID getClaimantId() { return claimantId; }
    public UUID getAssignedHandlerId() { return assignedHandlerId; }
    public ProductType getProductType() { return productType; }
    public String getMarket() { return market; }
    public String getCurrency() { return currency; }
    public ClaimStatus getStatus() { return status; }
    public LocalDate getIncidentDate() { return incidentDate; }
    public String getIncidentLocation() { return incidentLocation; }
    public String getDescription() { return description; }
    public BigDecimal getEstimatedLoss() { return estimatedLoss; }
    public BigDecimal getReserveAmount() { return reserveAmount; }
    public BigDecimal getApprovedAmount() { return approvedAmount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public String getDecisionReason() { return decisionReason; }
    public String getPaymentReference() { return paymentReference; }
    public Instant getSubmittedAt() { return submittedAt; }
    public Instant getSlaDueAt() { return slaDueAt; }
    public Instant getClosedAt() { return closedAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getRevision() { return revision; }
    public long getVersion() { return version; }
}
