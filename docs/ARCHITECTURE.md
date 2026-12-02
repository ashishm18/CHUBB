# Architecture & decisions

This document explains **what** was built, **why** each decision was made, what the **alternatives** were, and what it **costs**. Decisions are numbered (ADR-01…) so they can be referenced in the walkthrough.

---

## 1. Scope: what I prioritised, and why

The brief says the backend is the foundation and a strong backend with a partial frontend beats a rushed attempt at both. I took that literally.

**Built (in priority order):**
1. **Claim lifecycle as a real state machine.** It is the heart of the domain; everything else hangs off it.
2. **Authorisation that reflects the business**: claimants see only their own claims; handlers act only on claims assigned to them; approval is capped by a personal **authority limit**; managers can override and reassign.
3. **Reliable event publication** (transactional outbox → Kafka) and two consumers that answer the two "async" needs in the brief: **notifying claimants** and **liability exposure**.
4. **Handler workload**: SLA-ordered queue, "my open claims", overdue, and per-handler workload and performance.
5. **Angular app for both audiences**, with every core journey working end to end.
6. **Tests** on the parts that are expensive to get wrong: transitions, authorisation, and the event pipeline.

**Deliberately left out** (each is a "with more time" item, see §6): document/photo upload, real identity provider, payments integration, fraud scoring, multi-currency consolidation, SLA clock pausing, email/SMS, a full audit/event-sourcing model, frontend unit tests, CI pipeline.

---

## 2. Domain model

```
AppUser (CLAIMANT | HANDLER | MANAGER, team, authorityLimit)
   │ holds
   ▼
Policy (product MOTOR|PROPERTY, market, currency, coverageLimit, excess, period)   ← reference data
   │ 1..*
   ▼
Claim  ◄── aggregate root ──────────────────────────────────────────────────────
   status, incident (date, location, description), estimatedLoss,
   reserveAmount (insurer's liability estimate), approvedAmount, paidAmount,
   assignedHandler, submittedAt, slaDueAt, closedAt, revision, @version
   │ 1..*
   ▼
ClaimActivity (append-only timeline: SUBMITTED, ASSIGNED, INFO_REQUESTED, INFO_PROVIDED,
               NOTE, RESERVE_CHANGED, APPROVED, REJECTED, SETTLED, WITHDRAWN; internal flag)

Read side (built from events):  Notification,  ClaimExposureView
Infrastructure:                  OutboxEvent,   ProcessedEvent
```

Key domain concepts and where they live:

| Concept | Why it matters | Where |
|---|---|---|
| **Case reserve** | The insurer's running estimate of what a claim will cost. Outstanding liability is built from reserves. Starts as the claimant's estimate capped at the policy limit; the handler refines it. **Never shown to claimants.** | `Claim.reserveAmount`, `PUT /claims/{id}/reserve` |
| **Approved but unpaid** | After approval the liability is the approved amount until payment is made. | `ClaimExposureView.outstanding()` |
| **SLA** | A decision target per product (motor 5 days, property 10). Drives queue ordering and "overdue". | `ProductType.decisionSla`, `Claim.slaDueAt` |
| **Authority limit** | A handler may only approve up to their delegated limit; above it, a manager must approve. This is standard insurance governance. | `AppUser.authorityLimit`, `ClaimCommandService.approve` |
| **Timeline / activity** | Audit trail and claimant conversation in one place. `internal` entries (notes, reserve changes) are filtered out for claimants. | `ClaimActivity` |

### Claim state machine

```
 SUBMITTED ──assign──▶ UNDER_REVIEW ──approve──▶ APPROVED ──settle──▶ SETTLED
     │                   │    ▲     └──reject───▶ REJECTED
     │        requestInfo│    │infoProvided
     │                   ▼    │
     │                AWAITING_INFO
     └──────── withdraw (claimant, from any OPEN state) ──▶ WITHDRAWN
```
OPEN = {SUBMITTED, UNDER_REVIEW, AWAITING_INFO}; terminal = {REJECTED, SETTLED, WITHDRAWN}.

---

## 3. Decisions

### ADR-01 — One backend service (modular monolith), with seams for extraction
**Decision.** A single Spring Boot deployable, organised **by business module** (`claim`, `events`, `notification`, `exposure`, `workload`, `auth`, `policy`), not by technical layer.

**Why.**
- Claims, assessment and decisions form one **bounded context** with one consistency boundary: approving a claim must check its status, the policy limit and the handler's authority **atomically**. Splitting that across services would turn a local transaction into a distributed one (a saga) for no business gain.
- A 2–3 hour build. Microservices add deployment, network failure, contract versioning and distributed tracing before they add any value.
- **The seams are real, though.** The notification and exposure modules **never read the claim tables**. They are built only from the Kafka event contract and have their own consumer groups. Extracting either into its own service is a deployment change, not a redesign.

**Alternatives considered.** (a) Claims service + Notification service + Reporting service now: more to run, more to break, nothing to show for it in a demo. (b) Layered packages (`controllers/`, `services/`): hides the domain and makes future extraction harder.

**When I would split.** When a module needs to **scale or release independently** (exposure reporting with heavy queries), is **owned by another team** (notifications as a shared platform capability), or has a **different availability profile** (claimant-facing intake must stay up while back-office tools are down).

### ADR-02 — REST for commands and queries, Kafka for facts other parts of the business react to
This is the "what uses which" question in the brief.

| Interaction | Transport | Reason |
|---|---|---|
| User submits / approves / requests info | **REST (sync)** | The user needs an immediate answer: validation errors, "not permitted", "someone else changed this". The command either succeeded or it didn't. |
| UI reads claims, queue, workload | **REST (sync)** | Read-your-own-writes: a handler acting on a claim must see its current state. |
| "Claim X was approved" → notify claimant | **Kafka (async)** | The claimant notification must not slow down, or fail, the approval. Email/SMS gateways are slow and flaky. |
| "Claim X reserve changed" → liability view | **Kafka (async)** | Reporting is a different concern, tolerates seconds of lag, and may live in another service or warehouse later. |
| Future: payments, fraud scoring, document OCR, data lake, regulator reporting | **Kafka** | New consumers subscribe without the claims service changing (open/closed at the system level). |

**Rule of thumb:** *REST when the caller needs the answer to continue; events when the producer shouldn't have to know or wait for who cares.*

**Why not Kafka for commands too (e.g. "SubmitClaim" as a message)?** The UI would have to fire and forget, then poll for an outcome that might be "validation failed". That is strictly worse UX for no throughput benefit at this scale. Command messaging makes sense for long-running, system-to-system work (e.g. batch import from a broker portal), not for interactive users.

### ADR-03 — Transactional outbox (no dual write)
**Problem.** "Update DB, then `kafkaTemplate.send()`" is a dual write. If the process dies between the two, or Kafka is down, the DB says APPROVED but no event exists. The claimant is never told and liability is wrong. Sending first is worse: an event for a change that then rolls back.

**Decision.** `ClaimEventRecorder.record()` inserts the event into `outbox_event` **in the same DB transaction** as the claim change (enforced with `@Transactional(propagation = MANDATORY)`, so it cannot be called outside one). `OutboxRelay` polls unpublished rows in id order, publishes them, and marks them published.

**Guarantees and their costs.**
- **At-least-once** delivery. A crash after the send but before the mark causes a re-send. Consumers are idempotent (ADR-05).
- **Per-claim ordering**: Kafka key = `claimId` → same partition. The relay stops a batch at the first failure so a later event never overtakes an earlier one.
- **Latency** ≈ relay interval (1s).
- **Single relay instance assumed.** With multiple replicas I'd use `SELECT … FOR UPDATE SKIP LOCKED` or a ShedLock leader, or replace polling with **CDC (Debezium)** reading the outbox table from the Postgres WAL.
- Outbox rows are never pruned. Production needs a retention job.

### ADR-04 — Event contract: one versioned topic, event-carried state transfer
- Topic `claims.claim-events.v1`, 3 partitions, key `claimId`, JSON payload `ClaimEvent` with `schemaVersion`.
- **Each event carries a snapshot** of the claim's financially relevant state (status, reserve, approved, paid, market, product, currency, handler) plus a monotonically increasing `claimRevision`.
- **Why a snapshot, not just "ReserveChanged(+500)"?** Delta events force consumers to apply every event exactly once and in order, or their totals drift forever. With snapshots plus revision, a consumer just does an **upsert if `revision` is newer**. Duplicates and out-of-order events become harmless, and the projection can be **rebuilt by replaying the topic**.
- **Why one topic with an `eventType` rather than one topic per event?** Per-claim ordering across all lifecycle events needs them on one partition, so one topic.
- **Evolution:** additive changes only within v1; breaking change → `v2` topic and dual-publish during migration. In production I'd put the schema in a **schema registry** (Avro/JSON Schema) with compatibility checks in CI.

### ADR-05 — Idempotent consumers, a DLT, and a dev transport with no infrastructure
- `IdempotentDispatcher` records `(consumer, eventId)` in `processed_event` **in the same transaction** as the handler's side effects, so a handler runs at most once per event per consumer.
- Kafka listener: 3 retries with 1s back-off, then **dead-letter topic** `…v1.DLT`, so one poison message doesn't block a partition.
- **One consumer group per read model** (`claims-notifications`, `claims-exposure-projection`): each progresses and fails independently.
- **`app.events.transport=in-process`** (the default) sends the same JSON through the same dispatcher, in-JVM. **Why:** the app starts with `./mvnw spring-boot:run` and no Docker, which matters for a take-home assessed on "can be started locally". Switching to Kafka is one property. Both paths are tested.

### ADR-06 — Read models: what is eventually consistent, and what isn't
| View | Source | Consistency | Why |
|---|---|---|---|
| Claim detail, queue, my claims, search | `claim` table | **Strong** | Someone is about to act on it. |
| Team workload & performance | `claim` table, computed per request | **Strong** | Simple and correct at this scale. |
| Exposure (liability) | `claim_exposure_view`, built from events | **Eventual** (≈1s) | Reporting concern, designed to move out of this service. |
| Notifications | `notification`, built from events | **Eventual** | Side effect of a decision. |

The exposure response returns **`asOf`** and **`pendingEvents`** (unpublished outbox rows), and the UI shows them. **Being honest about staleness is part of the feature.**

A regression test (`seededStateIsPersisted_andMatchesTheEventBuiltProjection`) asserts that the projection and the source of truth agree on every status count.

### ADR-07 — Task-based commands, not CRUD/PATCH
`POST /claims/{id}/approve {amount, reason}` rather than `PATCH /claims/{id} {status: "APPROVED"}`.
- Each command has its own **validation** (an amount for approve, a reason for reject), its own **permission** (who may approve vs. who may withdraw), and its own **event**.
- The URL **is** the business intent. That gives a clean audit trail and makes the OpenAPI spec readable by a business analyst.
- Every command returns the updated `ClaimDetail`, so the UI re-renders without a second request.

### ADR-08 — Authorisation: three layers, and the server tells the UI what is allowed
1. **URL level** (`SecurityConfig`): `/api/staff/**` and `/api/exposure/**` require HANDLER/MANAGER.
2. **Per-claim** (`ClaimPermissions.isPermitted`): ownership, assignment, role. → **403**. For claimants, **404** instead of 403 on other people's claims, so claim IDs can't be probed (no existence leak).
3. **State** (`Claim` aggregate): is the transition legal? → **422**.

`ClaimPermissions.allowedActions()` combines 2 and 3, and every claim detail response includes it. **Angular renders buttons from that list.** The workflow rules exist in exactly one place, and the UI can't drift from the backend. The frontend role checks (route guards) are for **navigation and UX only, never for security**.

**Authority limit** is checked separately in `approve`. It's a property of the user, not of the claim's state.

### ADR-09 — Concurrency: optimistic locking
Two handlers click "Pick up" on the same claim at the same moment. `@Version` on `Claim` makes the second commit fail. `ApiExceptionHandler` maps that to **409 CONCURRENT_UPDATE**, and the UI reloads the claim and shows the message. Even without the race, the second pick-up is a **403**, because once the claim is assigned only a manager may take it.
**Why optimistic rather than pessimistic?** Conflicts are rare, and row locks held across user think-time are worse.

### ADR-10 — Security: stateless JWT; the service issues tokens only for the demo
- Spring Security **OAuth2 resource server**, HS256 JWT with claims `sub`, `uid`, `name`, `role`, 8h expiry; BCrypt passwords.
- `POST /api/auth/login` exists only so the demo is self-contained. **In production the IdP (Entra ID / Okta / Cognito) issues tokens.** Only the `JwtDecoder` bean changes (to `issuer-uri` + JWKS, RS256). All authorisation code stays the same, which is the reason for choosing the resource-server model.
- CSRF is disabled because there are **no cookies**: the token travels in the `Authorization` header. CORS is restricted to the UI origin, and in dev the Angular proxy removes CORS entirely.
- Token storage in `sessionStorage`: XSS-readable, an accepted trade-off for a demo. Production: BFF pattern with an httpOnly cookie, or the IdP SDK with in-memory tokens and silent refresh.
- The JWT secret has a dev default and is overridable via `APP_JWT_SECRET`. Startup fails if it is shorter than 32 bytes.

### ADR-11 — Persistence: relational, Flyway-owned schema, H2 for zero-setup
- Claims are relational and transactional (money, status, constraints), so an **RDBMS**. PostgreSQL is the production target.
- **Flyway owns the schema** (`ddl-auto=validate`). Hibernate never changes it. The SQL is written to run on both Postgres and H2 (in PostgreSQL mode).
- `numeric(19,2)` and `BigDecimal` for money, never `double`.
- The claim number comes from a DB sequence (`CLM-AU-2026-001000`): human-friendly, unique, market-prefixed. The UUID primary key keeps IDs non-guessable in URLs.
- Indexes match the access paths: `(assigned_handler_id, status)`, `(status, sla_due_at)`, `claimant_id`.
- **A bug I found and fixed:** with app-assigned UUIDs, Spring Data's `save()` treats the entity as existing and calls `merge()`, which returns a *copy*. Later changes to the original were silently lost while their events were still published. `Claim` now implements `Persistable` (see AI_JOURNAL).

### ADR-12 — Frontend: one Angular app, two audiences
- **Angular 16, standalone components** (no NgModules), `provideHttpClient(withInterceptors(...))`, functional guards, `inject()`.
- **Two lazy route trees**, `/claimant/**` and `/staff/**`, each behind a `canMatch` role guard. A claimant **never downloads the staff bundle**. The build output confirms the separate chunks.
- **`ClaimDetailComponent` is shared** by both areas. What differs is driven by data (`allowedActions`, `reserveAmount == null` for claimants, internal activities already filtered by the API), not by `if (role === …)` branches scattered through templates.
- `core/` holds singletons (auth, HTTP, API client, models), `shared/` holds presentational components, `features/` holds the screens.
- **State:** RxJS services and `async` pipe. No NgRx: the server is the source of truth and there is little client-only state. NgRx would add ceremony without value here.
- **Async UX:** notifications **poll** every 10s (one shared stream via `shareReplay`) plus an immediate refresh ~1.5s after the user acts. Upgrade path: **SSE** pushed by the notification consumer, with the same component contract.
- **Errors:** one helper turns any RFC 7807 ProblemDetail into one readable line.
- No UI library: plain SCSS keeps the bundle small and avoids Angular Material version-pinning issues. With more time I'd adopt the company's design system.

### ADR-13 — API contract: backend-owned, published as OpenAPI
**Who defines it?** For this build the **backend owns the contract** (code-first). springdoc publishes `/v3/api-docs` and Swagger UI, and the Angular models in `core/models.ts` mirror it by hand.
**Next step:** generate the TypeScript client from the spec in CI (`openapi-generator`), and fail the build on breaking changes (`openapi-diff`). For a contract shared by several teams I'd move to **contract-first** (the spec reviewed in a PR before code) and consumer-driven contract tests (Pact).

### ADR-14 — Testing strategy
| Level | What | Why |
|---|---|---|
| Unit | `ClaimStatusTest`: transitions, reserve cap, SLA, revision | Cheapest place to pin the core rules |
| Integration (MockMvc, full context, H2) | `ClaimWorkflowIntegrationTest`: full lifecycle claimant → settlement; claimant isolation (404); authority limit (403) vs manager; illegal transition (422); second pick-up (403); projection consistent with the DB | Proves HTTP + security + domain + outbox + consumers together |
| Integration (embedded Kafka) | `KafkaTransportIntegrationTest`: seed → outbox → Kafka → two consumer groups → both read models | Proves the real broker path without Docker |

Each Spring context gets its own in-memory DB (`src/test/resources/application.properties`), so tests don't leak state. Not done: Testcontainers against real Postgres, frontend unit and e2e tests, load tests.

---

## 4. Request and event flow (approve a claim)

```
Angular  ──POST /api/claims/{id}/approve──▶  ClaimController
                                              │
                                   ClaimCommandService.approve  (@Transactional)
                                     ├─ ClaimPermissions: assignee or manager?        → 403
                                     ├─ authority limit check                          → 403
                                     ├─ Claim.approve(): UNDER_REVIEW→APPROVED? ≤ limit? → 422
                                     ├─ insert ClaimActivity
                                     └─ ClaimEventRecorder → insert outbox_event
                                   COMMIT (claim + activity + outbox atomically; @Version → 409)
         ◀── 200 ClaimDetail (with new allowedActions) ──
                                              ⋮ ≤1s later
                                  OutboxRelay ── key=claimId ──▶ Kafka claims.claim-events.v1
                                                                  ├─▶ group claims-notifications
                                                                  │     → Notification for claimant
                                                                  └─▶ group claims-exposure-projection
                                                                        → upsert ClaimExposureView if newer revision
Angular (claimant) ── polls /api/notifications ──▶ "Claim … has been approved for AUD 3,000"
```

---

## 5. Known limitations (said up front, not discovered by the panel)

- Workload is computed in memory from open and recently closed claims. That's fine for thousands of claims; beyond that I'd use SQL aggregates or a projection.
- The exposure summary loads the whole projection table and groups in Java. Same remedy: `GROUP BY` in SQL.
- Exposure is per market in local currency. A group total needs an FX source and a reporting currency.
- The SLA clock doesn't pause while AWAITING_INFO, so claims waiting on the claimant count against the handler.
- No handler/team scoping by market. Every handler sees every market.
- Seed notifications are timestamped at startup, not back-dated.
- docker-compose / the Postgres profile haven't been executed on this machine yet (see README).
- The login page is reachable while signed in (shows the header). Cosmetic.

## 6. With more time (in the order I'd do them)

1. **Documents and evidence**: upload photos/quotes to object storage (S3/Azure Blob) via pre-signed URLs, with virus scanning as an async consumer.
2. **Real identity**: the company IdP, claimants via a customer identity platform, MFA for staff, and market/team data scoping.
3. **Run Testcontainers (Postgres + Kafka) in CI**, generate the OpenAPI client, frontend unit and Playwright e2e tests.
4. **Payments integration**: `CLAIM_APPROVED` consumed by a payments service. `SETTLED` comes back as an event, which turns settlement into a saga.
5. **Fraud/triage scoring** as a Kafka consumer that sets priority and auto-routes claims to teams by product and market.
6. **SSE/WebSocket push** for notifications and live queue updates.
7. **SLA pause/resume**, business-day calendars per market, escalation events for breaches.
8. **Exposure** in SQL or a warehouse, FX conversion, reserve history (IBNR is out of scope for claims ops).
9. **Observability**: OpenTelemetry traces across HTTP → outbox → Kafka (trace id in event headers), metrics for outbox lag and DLT depth with alerts.
10. **Outbox at scale**: Debezium CDC or SKIP LOCKED, plus a retention job.
