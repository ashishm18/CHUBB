package com.chubb.claims.seed;

import com.chubb.claims.auth.AppUser;
import com.chubb.claims.auth.AppUserRepository;
import com.chubb.claims.auth.Role;
import com.chubb.claims.claim.domain.*;
import com.chubb.claims.events.ClaimEventRecorder;
import com.chubb.claims.events.ClaimEventType;
import com.chubb.claims.policy.Policy;
import com.chubb.claims.policy.PolicyRepository;
import com.chubb.claims.policy.ProductType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Demo users, policies and claims in every lifecycle state, back-dated so SLA/overdue and
 * performance figures are meaningful on first launch. Claims go through the aggregate and the
 * outbox, so the notification and exposure read models are built the same way as for live data.
 *
 * All demo users have the password "password".
 */
@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final AppUserRepository users;
    private final PolicyRepository policies;
    private final ClaimRepository claims;
    private final ClaimActivityRepository activities;
    private final ClaimEventRecorder events;
    private final PasswordEncoder encoder;
    private final Clock clock;

    public DemoDataSeeder(AppUserRepository users, PolicyRepository policies, ClaimRepository claims,
                          ClaimActivityRepository activities, ClaimEventRecorder events,
                          PasswordEncoder encoder, Clock clock) {
        this.users = users;
        this.policies = policies;
        this.claims = claims;
        this.activities = activities;
        this.events = events;
        this.encoder = encoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        Instant now = clock.instant();
        String pw = encoder.encode("password");

        AppUser alice = users.save(user("alice", pw, "Alice Nguyen", "alice@example.com", Role.CLAIMANT, null, null, now));
        AppUser ben = users.save(user("ben", pw, "Ben Tan", "ben@example.com", Role.CLAIMANT, null, null, now));
        AppUser chen = users.save(user("chen", pw, "Chen Wei", "chen@example.com", Role.CLAIMANT, null, null, now));
        AppUser hannah = users.save(user("hannah", pw, "Hannah Lee", "hannah@example.com", Role.HANDLER, "APAC Motor", new BigDecimal("20000"), now));
        AppUser henry = users.save(user("henry", pw, "Henry Smith", "henry@example.com", Role.HANDLER, "APAC Property", new BigDecimal("50000"), now));
        users.save(user("maria", pw, "Maria Santos", "maria@example.com", Role.MANAGER, "APAC Claims", new BigDecimal("250000"), now));

        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        LocalDate start = today.minusMonths(6);
        LocalDate end = today.plusMonths(6);
        Policy aliceCar = policies.save(new Policy("AU-MOT-100234", alice.getId(), ProductType.MOTOR, "AU", "AUD", "2021 Toyota RAV4 - ABC123", new BigDecimal("45000"), new BigDecimal("750"), start, end));
        Policy aliceHome = policies.save(new Policy("AU-PRP-200871", alice.getId(), ProductType.PROPERTY, "AU", "AUD", "12 Harbour St, Sydney NSW", new BigDecimal("850000"), new BigDecimal("1000"), start, end));
        Policy benCar = policies.save(new Policy("SG-MOT-300412", ben.getId(), ProductType.MOTOR, "SG", "SGD", "2022 Honda Civic - SBA1234X", new BigDecimal("60000"), new BigDecimal("600"), start, end));
        Policy benCarMy = policies.save(new Policy("MY-MOT-310077", ben.getId(), ProductType.MOTOR, "MY", "MYR", "2020 Proton X70 - WXY 4321", new BigDecimal("120000"), new BigDecimal("500"), start, end));
        Policy chenFlat = policies.save(new Policy("HK-PRP-400190", chen.getId(), ProductType.PROPERTY, "HK", "HKD", "Flat 12B, 88 Robinson Rd, Mid-Levels", new BigDecimal("3000000"), new BigDecimal("5000"), start, end));
        Policy chenNz = policies.save(new Policy("NZ-PRP-410552", chen.getId(), ProductType.PROPERTY, "NZ", "NZD", "7 Lakeview Tce, Queenstown", new BigDecimal("900000"), new BigDecimal("1500"), start, end));

        // 1. Unassigned and already past SLA - should top the queue.
        submit(aliceCar, alice, 6, "Rear-ended at traffic lights on Parramatta Rd. Boot and bumper damaged.", "Parramatta Rd, Sydney", "6800");
        // 2. Fresh, unassigned.
        submit(aliceHome, alice, 1, "Burst pipe in upstairs bathroom flooded the hallway and ceiling below.", "12 Harbour St, Sydney", "18500");
        // 3. Under review with Hannah, reserve refined.
        Claim c3 = submit(benCar, ben, 3, "Side-swiped while parked at Orchard Rd carpark. Driver door and mirror.", "Orchard Rd, Singapore", "4200");
        assign(c3, hannah, 2);
        reserve(c3, hannah, "3900", 1);
        // 4. Waiting on the claimant.
        Claim c4 = submit(benCarMy, ben, 4, "Windscreen cracked by debris on the North-South Expressway.", "PLUS Highway km 212", "1800");
        assign(c4, hannah, 3);
        requestInfo(c4, hannah, "Please upload a photo of the windscreen and the repairer's quote.", 2);
        // 5. Property claim overdue with Henry.
        Claim c5 = submit(chenFlat, chen, 12, "Typhoon damage: living-room window shattered, water damage to flooring.", "Mid-Levels, Hong Kong", "95000");
        assign(c5, henry, 10);
        // 6. Approved, awaiting payment.
        Claim c6 = submit(chenNz, chen, 20, "Storm brought down a tree onto the garage roof.", "Queenstown", "32000");
        assign(c6, henry, 18);
        approve(c6, henry, "30500", "Repair quote verified by assessor", 3);
        // 7. Settled.
        Claim c7 = submit(aliceCar, alice, 25, "Hail damage to bonnet and roof during storm.", "Penrith, NSW", "5200");
        assign(c7, hannah, 24);
        approve(c7, hannah, "4450", "Assessed at approved repairer", 15);
        settle(c7, hannah, "PAY-AU-778812", 10);
        // 8. Rejected.
        Claim c8 = submit(benCar, ben, 15, "Engine failure on the PIE.", "Pan Island Expressway", "9000");
        assign(c8, hannah, 14);
        reject(c8, hannah, "Mechanical breakdown is excluded under section 4.2 of the policy wording.", 8);

        log.info("Seeded demo data: 6 users (password 'password'), 6 policies, {} claims", claims.count());
    }

    /** Stable ids per demo username, so a browser token survives a backend restart in dev. */
    private static AppUser user(String username, String pw, String name, String email, Role role, String team,
                                BigDecimal limit, Instant now) {
        UUID id = UUID.nameUUIDFromBytes(("demo-user:" + username).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return new AppUser(id, username, pw, name, email, role, team, limit, now);
    }

    private Instant daysAgo(int days) {
        return clock.instant().minus(Duration.ofDays(days)).minus(Duration.ofHours(2));
    }

    private Claim submit(Policy p, AppUser claimant, int daysAgo, String desc, String where, String estimate) {
        Instant at = daysAgo(daysAgo);
        Claim c = Claim.submit("CLM-%s-%d-%06d".formatted(p.getMarket(), LocalDate.ofInstant(at, ZoneOffset.UTC).getYear(), claims.nextClaimSequence()),
                p, claimant.getId(), LocalDate.ofInstant(at, ZoneOffset.UTC).minusDays(1), where, desc, new BigDecimal(estimate), at);
        claims.save(c);
        activity(c, ActivityType.SUBMITTED, claimant, "Claim lodged", false, at);
        events.record(c, ClaimEventType.CLAIM_SUBMITTED, null, claimant.getId(), null);
        return c;
    }

    private void assign(Claim c, AppUser handler, int daysAgo) {
        ClaimStatus prev = c.getStatus();
        c.assignTo(handler.getId(), daysAgo(daysAgo));
        activity(c, ActivityType.ASSIGNED, handler, "Assigned to " + handler.getDisplayName(), false, daysAgo(daysAgo));
        events.record(c, ClaimEventType.CLAIM_ASSIGNED, prev, handler.getId(), null);
    }

    private void reserve(Claim c, AppUser handler, String amount, int daysAgo) {
        ClaimStatus prev = c.getStatus();
        BigDecimal old = c.getReserveAmount();
        c.changeReserve(new BigDecimal(amount), new BigDecimal("1000000000"), daysAgo(daysAgo));
        activity(c, ActivityType.RESERVE_CHANGED, handler, "Reserve " + old + " -> " + amount + ": repairer quote received", true, daysAgo(daysAgo));
        events.record(c, ClaimEventType.CLAIM_RESERVE_CHANGED, prev, handler.getId(), null);
    }

    private void requestInfo(Claim c, AppUser handler, String q, int daysAgo) {
        ClaimStatus prev = c.getStatus();
        c.requestInformation(daysAgo(daysAgo));
        activity(c, ActivityType.INFO_REQUESTED, handler, q, false, daysAgo(daysAgo));
        events.record(c, ClaimEventType.CLAIM_INFO_REQUESTED, prev, handler.getId(), q);
    }

    private void approve(Claim c, AppUser handler, String amount, String reason, int daysAgo) {
        ClaimStatus prev = c.getStatus();
        c.approve(new BigDecimal(amount), new BigDecimal("1000000000"), reason, daysAgo(daysAgo));
        activity(c, ActivityType.APPROVED, handler, "Approved " + c.getCurrency() + " " + amount + " - " + reason, false, daysAgo(daysAgo));
        events.record(c, ClaimEventType.CLAIM_APPROVED, prev, handler.getId(), reason);
    }

    private void settle(Claim c, AppUser handler, String ref, int daysAgo) {
        ClaimStatus prev = c.getStatus();
        c.settle(ref, daysAgo(daysAgo));
        activity(c, ActivityType.SETTLED, handler, "Payment issued, ref " + ref, false, daysAgo(daysAgo));
        events.record(c, ClaimEventType.CLAIM_SETTLED, prev, handler.getId(), null);
    }

    private void reject(Claim c, AppUser handler, String reason, int daysAgo) {
        ClaimStatus prev = c.getStatus();
        c.reject(reason, daysAgo(daysAgo));
        activity(c, ActivityType.REJECTED, handler, reason, false, daysAgo(daysAgo));
        events.record(c, ClaimEventType.CLAIM_REJECTED, prev, handler.getId(), reason);
    }

    private void activity(Claim c, ActivityType type, AppUser actor, String msg, boolean internal, Instant at) {
        activities.save(new ClaimActivity(c.getId(), type, actor.getId(), actor.getDisplayName(), msg, internal, at));
    }
}
