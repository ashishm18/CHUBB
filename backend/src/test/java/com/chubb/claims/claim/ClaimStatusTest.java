package com.chubb.claims.claim;

import com.chubb.claims.claim.domain.Claim;
import com.chubb.claims.claim.domain.ClaimStatus;
import com.chubb.claims.common.BusinessRuleException;
import com.chubb.claims.policy.Policy;
import com.chubb.claims.policy.ProductType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class ClaimStatusTest {

    private final Instant now = Instant.parse("2026-06-01T00:00:00Z");
    private final Policy policy = new Policy("AU-1", UUID.randomUUID(), ProductType.MOTOR, "AU", "AUD", "Car",
            new BigDecimal("10000"), new BigDecimal("500"), LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));

    private Claim newClaim(String estimate) {
        return Claim.submit("CLM-1", policy, UUID.randomUUID(), LocalDate.parse("2026-05-30"), "Sydney",
                "Rear-ended at lights", new BigDecimal(estimate), now);
    }

    @Test
    void initialReserveIsEstimateCappedAtCoverageLimit() {
        assertThat(newClaim("2500").getReserveAmount()).isEqualByComparingTo("2500");
        assertThat(newClaim("99999").getReserveAmount()).isEqualByComparingTo("10000");
    }

    @Test
    void slaDependsOnProduct() {
        assertThat(newClaim("100").getSlaDueAt()).isEqualTo(now.plus(ProductType.MOTOR.decisionSla()));
    }

    @Test
    void happyPathToSettlementBumpsRevisionEachStep() {
        Claim c = newClaim("2500");
        c.assignTo(UUID.randomUUID(), now);
        c.requestInformation(now);
        c.informationProvided(now);
        c.approve(new BigDecimal("2000"), policy.getCoverageLimit(), "ok", now);
        c.settle("PAY-1", now);
        assertThat(c.getStatus()).isEqualTo(ClaimStatus.SETTLED);
        assertThat(c.getPaidAmount()).isEqualByComparingTo("2000");
        assertThat(c.getClosedAt()).isEqualTo(now);
        assertThat(c.getRevision()).isEqualTo(6);
    }

    @Test
    void cannotApproveBeforeReview() {
        Claim c = newClaim("2500");
        assertThatThrownBy(() -> c.approve(BigDecimal.TEN, policy.getCoverageLimit(), "x", now))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("SUBMITTED to APPROVED");
    }

    @Test
    void cannotApproveAboveCoverageLimit() {
        Claim c = newClaim("2500");
        c.assignTo(UUID.randomUUID(), now);
        assertThatThrownBy(() -> c.approve(new BigDecimal("10001"), policy.getCoverageLimit(), "x", now))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void closedClaimsAreTerminal() {
        Claim c = newClaim("2500");
        c.withdraw("changed my mind", now);
        assertThatThrownBy(() -> c.assignTo(UUID.randomUUID(), now)).isInstanceOf(BusinessRuleException.class);
        assertThat(ClaimStatus.WITHDRAWN.allowedNext()).isEmpty();
    }

    @Test
    void approvedClaimCannotBeWithdrawn() {
        assertThat(ClaimStatus.APPROVED.canTransitionTo(ClaimStatus.WITHDRAWN)).isFalse();
    }
}
