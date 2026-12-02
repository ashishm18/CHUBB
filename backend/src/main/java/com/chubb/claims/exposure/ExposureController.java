package com.chubb.claims.exposure;

import com.chubb.claims.claim.domain.ClaimStatus;
import com.chubb.claims.events.OutboxRepository;
import com.chubb.claims.policy.ProductType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manager view of outstanding liability. Served from the event-built projection, so it is
 * eventually consistent; the response says how fresh it is (asOf, pendingEvents).
 *
 * Amounts are reported per market in local currency. A group-level total needs an FX source
 * and a reporting currency - deliberately out of scope.
 */
@RestController
@RequestMapping("/api/exposure")
public class ExposureController {

    public record ExposureLine(String market, ProductType productType, String currency,
                               long openClaims, BigDecimal outstandingReserve,
                               long approvedUnpaidClaims, BigDecimal approvedUnpaid,
                               BigDecimal totalOutstanding, BigDecimal paidToDate) { }

    public record ExposureSummary(Instant asOf, long pendingEvents, Map<ClaimStatus, Long> claimsByStatus,
                                  List<ExposureLine> lines) { }

    private final ClaimExposureViewRepository views;
    private final OutboxRepository outbox;

    public ExposureController(ClaimExposureViewRepository views, OutboxRepository outbox) {
        this.views = views;
        this.outbox = outbox;
    }

    @GetMapping("/summary")
    public ExposureSummary summary() {
        List<ClaimExposureView> all = views.findAll();

        Map<ClaimStatus, Long> byStatus = new EnumMap<>(ClaimStatus.class);
        for (ClaimStatus s : ClaimStatus.values()) byStatus.put(s, 0L);
        all.forEach(v -> byStatus.merge(v.getStatus(), 1L, Long::sum));

        Map<String, List<ClaimExposureView>> groups = all.stream().collect(Collectors.groupingBy(
                v -> v.getMarket() + "|" + v.getProductType() + "|" + v.getCurrency(), TreeMap::new, Collectors.toList()));

        List<ExposureLine> lines = new ArrayList<>();
        groups.values().forEach(group -> {
            ClaimExposureView first = group.get(0);
            long open = group.stream().filter(v -> v.getStatus().isOpen()).count();
            BigDecimal reserve = sum(group.stream().filter(v -> v.getStatus().isOpen()).map(ClaimExposureView::outstanding));
            long approvedCount = group.stream().filter(v -> v.getStatus() == ClaimStatus.APPROVED).count();
            BigDecimal approved = sum(group.stream().filter(v -> v.getStatus() == ClaimStatus.APPROVED).map(ClaimExposureView::outstanding));
            BigDecimal paid = sum(group.stream().map(ClaimExposureView::getPaidAmount).filter(Objects::nonNull));
            lines.add(new ExposureLine(first.getMarket(), first.getProductType(), first.getCurrency(),
                    open, reserve, approvedCount, approved, reserve.add(approved), paid));
        });

        Instant asOf = all.stream().map(ClaimExposureView::getUpdatedAt).max(Comparator.naturalOrder()).orElse(null);
        return new ExposureSummary(asOf, outbox.countByPublishedAtIsNull(), byStatus, lines);
    }

    private static BigDecimal sum(java.util.stream.Stream<BigDecimal> values) {
        return values.reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
