package com.chubb.claims.policy;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Read-only reference data. In the real estate this lives in the policy admin system and
 * would be fetched/cached via its API; here it is seeded locally.
 */
@Entity
@Table(name = "policy")
public class Policy {
    @Id
    private UUID id;
    private String policyNumber;
    private UUID holderId;
    @Enumerated(EnumType.STRING)
    private ProductType productType;
    private String market;
    private String currency;
    private String insuredItem;
    private BigDecimal coverageLimit;
    private BigDecimal excess;
    private LocalDate startDate;
    private LocalDate endDate;

    protected Policy() { }

    public Policy(String policyNumber, UUID holderId, ProductType productType, String market, String currency,
                  String insuredItem, BigDecimal coverageLimit, BigDecimal excess, LocalDate startDate, LocalDate endDate) {
        this.id = UUID.randomUUID();
        this.policyNumber = policyNumber;
        this.holderId = holderId;
        this.productType = productType;
        this.market = market;
        this.currency = currency;
        this.insuredItem = insuredItem;
        this.coverageLimit = coverageLimit;
        this.excess = excess;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(startDate) && !date.isAfter(endDate);
    }

    public UUID getId() { return id; }
    public String getPolicyNumber() { return policyNumber; }
    public UUID getHolderId() { return holderId; }
    public ProductType getProductType() { return productType; }
    public String getMarket() { return market; }
    public String getCurrency() { return currency; }
    public String getInsuredItem() { return insuredItem; }
    public BigDecimal getCoverageLimit() { return coverageLimit; }
    public BigDecimal getExcess() { return excess; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
}
