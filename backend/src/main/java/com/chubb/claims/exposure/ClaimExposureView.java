package com.chubb.claims.exposure;

import com.chubb.claims.claim.domain.ClaimStatus;
import com.chubb.claims.events.ClaimEvent;
import com.chubb.claims.policy.ProductType;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Projection row: the latest financially-relevant snapshot of one claim, built only from events. */
@Entity
@Table(name = "claim_exposure_view")
public class ClaimExposureView {
    @Id
    private UUID claimId;
    private String claimNumber;
    private String market;
    @Enumerated(EnumType.STRING)
    private ProductType productType;
    private String currency;
    @Enumerated(EnumType.STRING)
    private ClaimStatus status;
    private BigDecimal reserveAmount;
    private BigDecimal approvedAmount;
    private BigDecimal paidAmount;
    private long claimRevision;
    private Instant updatedAt;

    protected ClaimExposureView() { }

    public static ClaimExposureView from(ClaimEvent e) {
        ClaimExposureView v = new ClaimExposureView();
        v.claimId = e.claimId();
        v.apply(e);
        return v;
    }

    /** Last-writer-wins by claim revision: older or duplicate events are ignored. */
    public boolean apply(ClaimEvent e) {
        if (e.claimRevision() <= claimRevision) {
            return false;
        }
        claimNumber = e.claimNumber();
        market = e.market();
        productType = e.productType();
        currency = e.currency();
        status = e.status();
        reserveAmount = e.reserveAmount();
        approvedAmount = e.approvedAmount();
        paidAmount = e.paidAmount();
        claimRevision = e.claimRevision();
        updatedAt = e.occurredAt();
        return true;
    }

    /** Outstanding liability: case reserve while open; approved-but-unpaid once approved; zero once closed. */
    public BigDecimal outstanding() {
        if (status.isOpen()) return reserveAmount;
        if (status == ClaimStatus.APPROVED) return approvedAmount.subtract(paidAmount == null ? BigDecimal.ZERO : paidAmount);
        return BigDecimal.ZERO;
    }

    public UUID getClaimId() { return claimId; }
    public String getClaimNumber() { return claimNumber; }
    public String getMarket() { return market; }
    public ProductType getProductType() { return productType; }
    public String getCurrency() { return currency; }
    public ClaimStatus getStatus() { return status; }
    public BigDecimal getReserveAmount() { return reserveAmount; }
    public BigDecimal getApprovedAmount() { return approvedAmount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public long getClaimRevision() { return claimRevision; }
    public Instant getUpdatedAt() { return updatedAt; }
}
