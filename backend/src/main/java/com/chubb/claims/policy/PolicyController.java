package com.chubb.claims.policy;

import com.chubb.claims.auth.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {

    public record PolicyView(UUID id, String policyNumber, ProductType productType, String market, String currency,
                             String insuredItem, BigDecimal coverageLimit, BigDecimal excess,
                             LocalDate startDate, LocalDate endDate) {
        static PolicyView of(Policy p) {
            return new PolicyView(p.getId(), p.getPolicyNumber(), p.getProductType(), p.getMarket(), p.getCurrency(),
                    p.getInsuredItem(), p.getCoverageLimit(), p.getExcess(), p.getStartDate(), p.getEndDate());
        }
    }

    private final PolicyRepository policies;

    public PolicyController(PolicyRepository policies) { this.policies = policies; }

    /** The claimant's own policies, used to populate the "report an incident" form. */
    @GetMapping("/mine")
    public List<PolicyView> mine(CurrentUser me) {
        return policies.findByHolderIdOrderByPolicyNumber(me.id()).stream().map(PolicyView::of).toList();
    }
}
