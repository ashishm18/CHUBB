# Walkthrough & interview preparation

How to use this: read §1–§2 until you can say them without notes. Work through §3 out loud. For every answer, open the file it points to and find the line. **The panel will probe anything you can't defend**, and "let me show you where that happens" beats any memorised answer.

---

## 1. The 60-second pitch

> "I built a claims platform with one Spring Boot service and one Angular app serving claimants and claims staff. I put most of the time into the backend, as the brief asked.
> The core is a **claim aggregate with an explicit state machine**, task-based REST commands, and **three layers of authorisation**: role, per-claim ownership or assignment, and state. It also enforces a handler's **approval authority limit**.
> Anything the rest of the business reacts to (claimant notifications, liability exposure) goes through a **transactional outbox to Kafka**, keyed by claim ID, with **idempotent consumers** and a dead-letter topic. Interactive actions stay on **synchronous REST** because the user needs the answer.
> It runs with one command and no Docker, using an in-process event transport. Kafka and Postgres are one profile away and covered by an embedded-Kafka test.
> On the frontend, claimant and staff areas are **lazy-loaded behind canMatch role guards**, and the shared claim screen renders its buttons from an **allowedActions list the server computes**, so workflow rules live only in the backend."

---

## 2. Presentation script (15–20 min)

| Min | Show | Say |
|---|---|---|
| 0–2 | README | Problem, the two audiences, what I prioritised and why (backend first, per the brief). |
| 2–6 | ARCHITECTURE §2–3 diagrams | Domain model and **state machine**. Why one service (ADR-01). **REST vs Kafka rule** (ADR-02). |
| 6–9 | `ClaimEventRecorder`, `OutboxRelay`, `IdempotentDispatcher` | Dual-write problem → outbox. At-least-once → idempotency. Key = claimId → ordering. Snapshot + revision (ADR-04). |
| 9–15 | **Live demo** (below) | |
| 15–17 | Tests: `ClaimWorkflowIntegrationTest`, `KafkaTransportIntegrationTest` | What's tested and why those parts. |
| 17–20 | ARCHITECTURE §5–6, AI_JOURNAL | Honest limitations, the persistence bug the AI introduced that I found, what's next. |

### Demo path (rehearse it twice; ~6 min)
1. **hannah** (handler) → Worklist: *My open claims* (2) → *Unassigned queue*: the top claim is overdue. "Ordered by SLA, not arrival."
2. Open it → **Pick up claim** → status becomes Under review. Point out that **the buttons come from `allowedActions`**.
3. **Approve 25,000** → the error says it exceeds AUD 20,000 authority. "Delegated authority: a 403 from the server, not hidden UI."
4. **Request information** ("photos please") → Awaiting info.
5. Sign out → **alice** → the bell shows a notification. "That went DB → outbox → relay → consumer → notification, asynchronously." Click it → **Respond to request**. Point out **no reserve shown** and no internal notes.
6. Sign out → **maria** (manager) → open the same claim → **Approve** 6,500 (within her limit) → **Record payment**.
7. **Exposure** page: AU Motor reserve moved to paid. Point out `asOf` and "0 events pending": "This view is eventually consistent, and it says so."
8. **Workload** page: per-handler open, overdue, oldest, 30-day cycle time.
9. Optional: Swagger UI at `:8080/swagger-ui.html`, showing the contract the frontend consumes.

Have **`docker compose up` + `-Dspring-boot.run.profiles=postgres,kafka`** tested beforehand. If you have time, show Kafka UI (`:8090`) with the topic, partitions and two consumer groups. If it fails live, fall back to "the embedded-Kafka test proves this path", which is why that test exists.

---

## 3. Q&A bank

### Architecture & boundaries
**Q: Why one service, not microservices?**
One bounded context with one consistency boundary. Approve must check status, policy limit and authority atomically. Splitting it turns a local transaction into a saga. The seams exist already: notification and exposure only consume events and never touch claim tables, so either can be extracted without redesign. I'd split for independent scaling or release cadence, separate team ownership, or different availability needs. *(ADR-01)*

**Q: Where would you draw service boundaries if you did split?**
1) Claims (intake + lifecycle, system of record). 2) Notifications (a platform capability shared with policy, billing and so on). 3) Claims analytics/exposure (read-heavy, could be a warehouse). 4) Later: payments, documents, fraud. Policy stays external: it's owned by the policy admin system.

**Q: How does the frontend serve two user types?**
One app, two lazy route trees behind `canMatch` role guards (`app.routes.ts`, `core/role.guard.ts`). `canMatch` rather than `canActivate` means the other area's code isn't even downloaded. The shared claim detail differs by **data** (allowedActions, null reserve, filtered timeline), not by role branches in templates. Real security is server-side; guards are UX.

**Q: Who owns the API contract?**
Today the backend, code-first, published as OpenAPI by springdoc. The TS models mirror it by hand, which is a risk I'd remove by generating the client in CI and running `openapi-diff` for breaking changes. With multiple consumer teams: contract-first plus consumer-driven contract tests (Pact). *(ADR-13)*

### REST vs Kafka (they will push hard here)
**Q: What uses REST and what uses Kafka, and why?**
REST when the caller needs the answer to continue: all user commands and screen reads. Kafka for facts other parts of the business react to, where the producer shouldn't know or wait: notifications and exposure today; payments, fraud, documents and the data lake later. *(ADR-02)*

**Q: Why not make submit-claim async via Kafka for resilience?**
The user would lose immediate validation feedback and need to poll for "did it work?". Intake volume per market is low, a synchronous DB insert is milliseconds, and the DB is already a dependency. I'd use command messaging for bulk system-to-system intake (broker portals, batch), or if intake had to survive a DB outage, with a queue-backed intake service.

**Q: Why not just call the notification service over REST after commit?**
Then the approval's latency and availability depend on the notification service. And after-commit calls lose events when the process crashes. The outbox gives durability. Kafka gives fan-out to N consumers without the producer changing.

**Q: Why not use `@TransactionalEventListener(AFTER_COMMIT)` + KafkaTemplate?**
It's still a dual write. If the app crashes after commit and before the send, the event is lost forever. The outbox persists intent in the same transaction.

**Q: Why not Kafka transactions / exactly-once?**
Kafka transactions give exactly-once between Kafka topics. They can't include my Postgres write. Across a DB and Kafka you get at-least-once plus idempotent consumers, which is the standard answer.

**Q: Why not Debezium/CDC?**
That's the better production relay: no polling, reads the WAL, scales. But it needs Kafka Connect infrastructure. A polling relay is ~50 lines and makes the pattern visible. Same outbox table either way, so it's a drop-in swap.

**Q: What happens if Kafka is down?**
Commands still succeed: they only write to the DB. Events pile up in the outbox. The relay logs failures, increments `attempts`, and retries every second. The exposure page shows `pendingEvents` > 0, so staleness is visible. When Kafka returns, events flow in order.

**Q: What if a consumer keeps failing on one message?**
3 retries with back-off, then it goes to `claims.claim-events.v1.DLT`, so the partition isn't blocked. Ops alert on DLT depth, fix, then replay.

**Q: Ordering?**
Key = claimId, so all events of a claim go to one partition, and Kafka guarantees order within a partition. The relay publishes in outbox id order and stops at the first failure. Even so, the projection uses `claimRevision` and ignores stale events, so it's correct even if order breaks.

**Q: Duplicates?**
At-least-once by design. `processed_event (consumer, event_id)` is written in the same transaction as the handler's effect, so the handler is a no-op the second time. The exposure projection is idempotent anyway (revision check).

**Q: Why 3 partitions? Why replication 1?**
Local dev. Partitions bound consumer parallelism per group; I'd size from throughput. Production: replication factor 3, `min.insync.replicas=2`, `acks=all` (already set), idempotent producer (already set).

**Q: How would you evolve the event schema?**
Additive-only within v1, with consumers ignoring unknown fields. A breaking change goes to a `v2` topic with dual-publish while consumers migrate. In production, a schema registry with compatibility checks in CI. *(ADR-04)*

**Q: Why event-carried state rather than thin events ("claim 123 changed")?**
Thin events make every consumer call back into the claims API. That's coupling plus load, and it fails when the API is down. Snapshot plus revision makes consumers autonomous and replayable. The cost is bigger payloads and exposing more data on the topic, which needs topic ACLs. PII is minimal: IDs, amounts, no names.

### Domain & data
**Q: Walk me through the state machine. Why is APPROVED → WITHDRAWN not allowed?**
`ClaimStatus.allowedNext()`. Once the insurer has committed to pay, the claimant can't unilaterally cancel. That's a business process (reversal) needing staff action, which I'd add as a separate command.

**Q: Where are the rules enforced: controller, service or entity?**
State legality is in the **entity** (`Claim.transitionTo`), so no caller can bypass it. *Who* may do it is in the **application service** via `ClaimPermissions`. Validation of input shape is on the **DTO** (Bean Validation). Each layer has one job.

**Q: What is the reserve, and why hide it from claimants?**
The insurer's estimate of ultimate cost. It's the basis of liability reporting. Revealing it anchors negotiations, so it's internal: `reserveAmount` is null in claimant DTOs, and reserve changes are internal activities.

**Q: How do you compute outstanding liability?**
Open claims → case reserve. Approved-unpaid → approved minus paid. Closed → 0. Grouped by market, product and currency (`ClaimExposureView.outstanding()`, `ExposureController`). There's no group total, because that needs FX, and I said so rather than summing AUD and HKD.

**Q: What does a claims officer need to manage workload?**
What's mine and what's urgent: my open claims, the unassigned queue sorted by SLA, overdue, waiting-on-customer separately (the ball isn't in their court), approved-awaiting-payment. Managers need per-person load, oldest open, 30-day cycle time and outcome rate to balance work. That's `WorkloadController`.

**Q: Why UUID ids AND a claim number?**
UUIDs are non-guessable in URLs, can be generated without the DB, and are safe to merge across markets. The claim number is a human-friendly reference for phone calls and letters.

**Q: Why BigDecimal / numeric(19,2)?**
Floating point can't represent 0.10 exactly. Money must be exact.

**Q: Why H2 if production is Postgres? Isn't that risky?**
It's a trade-off for "starts with one command". I reduce the risk with H2's PostgreSQL mode, portable SQL in Flyway, `ddl-auto=validate`, and a `postgres` profile. The right fix, which I'd do next, is running the integration tests with **Testcontainers Postgres** in CI so the real engine is tested.

**Q: Tell me about the bug you found.** *(Strong story, so tell it.)*
"`Claim` has an app-assigned UUID. Spring Data's `save()` decides new vs existing by `id == null`, so it called `merge()`, which returns a *copy*. The seeder kept mutating the original (assign, approve, settle). Those changes never reached the DB, but the events recorded from the original were published. Result: the exposure view showed claims as approved while the table said submitted. I found it in the UI: Hannah's worklist was empty. I fixed it with `Persistable<UUID>` + `@PostPersist/@PostLoad` and added a regression test asserting that the DB and the projection agree. Lesson: **the AI's code passed its own tests**. Browser testing against realistic data caught it."

### Concurrency, consistency, reliability
**Q: Two handlers pick up the same claim simultaneously?**
`@Version` optimistic lock → the second commit fails → 409 → UI reloads and shows who has it. Sequentially, the second is a 403 (assigned to someone else, not a manager).

**Q: Why optimistic over pessimistic locking?**
Conflicts are rare. Pessimistic locks held across user think-time hurt throughput and risk deadlocks.

**Q: Which reads are strongly consistent and which eventual?**
Claim screens, queue and workload are strong (the claim table). Exposure and notifications are eventual (events). The UI shows `asOf` and pending events. *(ADR-06)*

**Q: How do you handle the async nature across both tiers?**
Backend: outbox + Kafka + idempotent consumers. Frontend: commands return the updated claim immediately (sync), and things produced asynchronously (notifications) are polled, with an immediate refresh after the user acts. Next step: SSE push.

**Q: Running two instances, what breaks?**
The outbox relay: both would publish the same rows (duplicates, which consumers tolerate, but ordering gets messy). Fix with `FOR UPDATE SKIP LOCKED`, ShedLock, or CDC. Everything else is stateless (JWT), so it scales horizontally.

### Security
**Q: Why does the service issue its own JWTs?**
To keep the demo self-contained. It's built as an OAuth2 **resource server**, so in production the IdP issues tokens and only the `JwtDecoder` changes (issuer-uri, JWKS, RS256). No authorisation code changes.

**Q: Why 404 instead of 403 for another claimant's claim?**
A 403 confirms the claim exists, so IDs could be enumerated. 404 leaks nothing. Staff get 403s because they're allowed to know claims exist.

**Q: CSRF disabled, isn't that insecure?**
CSRF exploits cookies the browser sends automatically. There are none: the token is sent explicitly in a header. If I moved to an httpOnly cookie (BFF), I'd re-enable CSRF protection.

**Q: Token in sessionStorage?**
Readable by XSS, an accepted demo trade-off. Production: BFF with an httpOnly SameSite cookie, or in-memory tokens with silent refresh from the IdP SDK. Plus a strict CSP.

**Q: What else would a security review flag?**
No rate limiting on login, no audit of reads (claims contain PII), no field-level encryption, a default dev secret (overridable, and startup fails if it's too short), and no market-based data scoping.

### Frontend (Angular 16)
**Q: Standalone components vs NgModules?**
Standalone is the direction since v14 and the default in new projects from v17. Fewer files, explicit imports per component, better tree-shaking and lazy loading via `loadComponent`.

**Q: canMatch vs canActivate?**
`canActivate` runs after the route matches, so the lazy chunk is already fetched. `canMatch` stops the match, so the chunk is never downloaded, and the router can fall through to another route.

**Q: How does the interceptor work?**
A functional `HttpInterceptorFn` registered with `provideHttpClient(withInterceptors([...]))`. It adds the bearer token for `/api/` URLs, and on a 401 it logs out and redirects.

**Q: Explain the notification stream.**
`user$ → switchMap(user ? merge(timer(0,10s), refresh$) → switchMap(http.get) : of(empty)) → shareReplay({bufferSize:1, refCount:true})`. `switchMap` cancels an in-flight poll on logout or user change. `shareReplay` means the header and any other subscriber share **one** poll. `refCount` stops polling when nobody is subscribed. `catchError` keeps a single failed poll from killing the stream.

**Q: Why no NgRx?**
The server is the source of truth, and screens load fresh data. There's little shared client state. NgRx would add boilerplate without benefit. I'd reconsider for offline drafts or complex cross-screen state.

**Q: Why render buttons from allowedActions? Isn't that a lot of coupling to the backend?**
It's the *right* coupling. The workflow is a business rule and must live in one place. Otherwise the UI shows "Approve" when the server will 403/422, or hides something that's actually allowed. The UI owns presentation (labels, forms, order), and the server owns permission.

**Q: Why `paramMap.subscribe` instead of the snapshot in claim detail?**
Clicking a notification for another claim while on a claim page reuses the component. The snapshot wouldn't change, so I subscribe, with `takeUntilDestroyed()` for cleanup.

### Testing
**Q: What's tested and what isn't?**
See ADR-14. The emphasis is on the state machine, authorisation outcomes (404/403/422) and the event pipeline including real Kafka. Missing: Testcontainers Postgres, frontend unit and e2e, load tests, and contract tests.

**Q: Why the embedded-Kafka test?**
Docker wasn't available, and I didn't want to claim Kafka works without proof. It runs seed → outbox → broker → two consumer groups → both read models.

### Time & AI
**Q: How did you split your time?**
Domain and backend first (model, state machine, security, outbox, tests), then frontend, then docs. Be truthful about the hours you actually spent.

**Q: How did you use AI? What did you override?**
Use AI_JOURNAL.md, **written in your own words and truthfully**. Good examples are already in it: catching the merge/persist bug, rejecting Kafka-for-commands, H2 vs Postgres, scoping out file upload, the `redirectTo` function that Angular 16 doesn't support, `@Transactional(MANDATORY)` on the recorder. Be ready to say what you personally checked line by line.

**Q: What would you do differently?**
Testcontainers from the start rather than H2. Generate the TS client from OpenAPI from day one. Push the workload/exposure aggregation into SQL. Put a market column on staff for data scoping early, because it's harder to retrofit.

---

## 4. Concepts you must be able to explain from scratch

| Concept | One-line explanation | Where in code |
|---|---|---|
| Dual-write problem | Two systems (DB and broker) can't be updated atomically, so one can succeed while the other fails | — |
| Transactional outbox | Write the event to a DB table in the same transaction; a relay publishes it later | `ClaimEventRecorder`, `OutboxRelay` |
| At-least-once + idempotency | Retries can cause duplicates; consumers make duplicates harmless | `IdempotentDispatcher` |
| Kafka partition / key | Same key → same partition → ordered; partitions = parallelism | `KafkaEventTransport` |
| Consumer group | Each group gets every message once; each read model has its own group | `KafkaEventConfig.Listeners` |
| DLT | Park poison messages after N retries so the partition keeps moving | `kafkaErrorHandler` |
| Event-carried state transfer | Events carry the state consumers need, so no call-backs | `ClaimEvent` |
| CQRS (light) | Separate write model (aggregate) from read models (projections) | `exposure/`, `notification/` |
| Aggregate root | The only entry point that changes a consistency boundary; enforces invariants | `Claim` |
| Optimistic locking | Version column; a stale update fails rather than overwriting | `Claim.version`, 409 |
| JPA persist vs merge | `persist` makes this instance managed; `merge` returns a managed **copy** | `Claim implements Persistable` |
| OAuth2 resource server | The API validates tokens someone else issued; it doesn't manage sessions | `SecurityConfig` |
| RFC 7807 | Standard JSON error body: type, title, status, detail + extensions | `ApiExceptionHandler` |
| canMatch / lazy loading | Route-level code splitting gated by role | `app.routes.ts` |
| switchMap / shareReplay | Cancel the previous inner stream / share one execution among subscribers | `NotificationService` |

---

## 5. "Why not X?" quick answers

- **Why not GraphQL?** Few screens, task-based commands map naturally to REST, and the team already runs REST and Kafka.
- **Why not WebSockets?** Server→client only is needed, so SSE is simpler. Polling is fine at this scale.
- **Why not MongoDB?** Transactional money data with relations and constraints, and the outbox needs the same transaction.
- **Why not Redis caching?** No measured hotspot. The cache-invalidation cost isn't justified. Exposure is already a precomputed projection.
- **Why not event sourcing?** The audit need is met by the activity timeline plus events, without ES's replay, snapshot and versioning complexity. I'd consider it if regulators required full state reconstruction at any point in time.
- **Why not Lombok?** Records cover DTOs. Entities have explicit getters and no setters on purpose (intention-revealing methods only).
- **Why not MapStruct?** A handful of mappings, and explicit code is clearer to review.
- **Why not Angular Material?** Bundle size and version coupling. I'd use the company design system in reality.
- **Why not a Saga for settlement?** Payment is out of scope. Once a payments service exists, settlement becomes a saga (APPROVED → PaymentRequested → PaymentCompleted/Failed).

---

## 6. Questions to ask the panel
- How are claims and policy systems integrated today? Is there a canonical event model across the six markets?
- How do you handle market-specific regulation (e.g. data residency) in a shared APAC platform?
- What does the Kafka platform look like: managed (Confluent/MSK), schema registry, ownership of topics?
- How do Angular teams share components across both platforms: a design system, Nx monorepo, module federation?
- How do you measure success for claims ops: cycle time, first-contact resolution, NPS?

---

## 7. Before the interview checklist
- [ ] Run `./mvnw test` and `npm run build` on the machine you'll present from.
- [ ] Run `docker compose up -d` and the `postgres,kafka` profile once. Fix anything that breaks and note it in the journal.
- [ ] Rehearse the demo path twice, with timings.
- [ ] Read every file in `claim/`, `events/` and `core/` until you could rewrite it.
- [ ] Rewrite AI_JOURNAL.md in your own words, with your real prompts, times, and what *you* reviewed.
- [ ] Push to a git host if required. Commit history is already granular.
