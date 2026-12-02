# AI working journal

> **Note to self before submitting:** this log was drafted from the AI session that generated the code. Rewrite it in your own voice. Add your real prompts and timestamps, and record honestly what *you* reviewed, questioned or changed. The panel will probe it. Don't claim reviews you didn't do.

Tool: Claude (Claude Code desktop app), used as the primary code generator. Format: **asked → accepted / challenged / overrode → why**.

---

### 1. Kick-off
- **Asked:** complete the brief with Angular 16, Java 17/21, Spring Boot; document every architectural decision; prepare me for the Q&A.
- **Accepted:** backend-first allocation (the brief rewards it), a modular monolith, H2 by default so it runs without Docker, Kafka behind a profile.
- **Challenged:** whether to build multiple services to "show microservices". Rejected: one consistency boundary, and the time is better spent on correctness. The seam is shown instead: consumers only read events. → ADR-01.

### 2. Toolchain
- No global Maven and Docker not running. Used the Maven wrapper from a Spring Initializr download. Initializr now only offers Boot 4.x, so I **overrode** that and pinned **Spring Boot 3.4.5**, a mature 3.x line whose APIs (Security 6, springdoc 2.x) are well understood.
- Node 22 with Angular CLI 16 works for build and serve, despite not being an officially supported pairing for v16.

### 3. REST vs Kafka split
- **Accepted:** REST for every user command and read. Kafka only for downstream reactions (notifications, exposure).
- **Rejected:** an AI-style "everything through Kafka, including SubmitClaim" design. It removes immediate validation feedback and forces the UI to poll for outcomes. → ADR-02.

### 4. Reliable publishing
- **Accepted:** transactional outbox + polling relay instead of `kafkaTemplate.send()` in the service.
- **Added deliberately:** `@Transactional(propagation = MANDATORY)` on the recorder, so the outbox write can never happen outside the claim's transaction.
- **Accepted with a documented limitation:** a single-instance relay. SKIP LOCKED/ShedLock/Debezium is noted for scale-out.

### 5. Event shape
- **Chose** snapshot events + `claimRevision` over delta events. Delta events make the exposure projection drift under duplicates or reordering. Revisions make upserts idempotent and replayable.

### 6. Persistence bug the generated code introduced (most important entry)
- **Symptom (found in browser testing, not by tests):** Hannah's "My open claims" was empty, although the seed assigns two claims to her. The exposure page still showed them as under review.
- **Root cause:** `Claim` has an application-assigned UUID. Spring Data `save()` treats a non-null id as existing and calls `merge()`, which returns a different managed instance. The seeder kept mutating the original detached object, so assignments, approvals and settlements never reached the DB, while their outbox events (built from the same object) were published.
- **Fix:** `Claim implements Persistable<UUID>` with a transient `isNew` flag cleared in `@PostPersist/@PostLoad`.
- **Guard:** new test `seededStateIsPersisted_andMatchesTheEventBuiltProjection` compares DB status counts with the projection.
- **Lesson:** 13 green tests didn't catch it, because the tests created their own claims through the HTTP path, where the instance wasn't mutated after `save`. Exercising the real UI with realistic seed data did.

### 7. Test isolation
- The embedded-Kafka test first failed: every Spring test context shared the same named in-memory H2 DB (`DB_CLOSE_DELAY=-1`), so the seeder skipped. **Fixed** with a random DB name per context in `src/test/resources/application.properties`.

### 8. Angular 16 version traps
- Generated routes used `redirectTo: () => ...` (a function), which only exists from Angular 18. **Overrode** with a `canActivate` guard returning a `UrlTree`.
- Avoided `@if/@for` control flow (Angular 17+) and signals-based inputs. Used `*ngIf/*ngFor`, which v16 supports.
- Claim detail first read the route id from a **snapshot**. Changed to a `paramMap` subscription so navigating from a notification to another claim reloads the view.

### 9. Authorisation design
- **Accepted:** a separate `ClaimPermissions` with `isPermitted` (role/ownership → 403) vs `isApplicable` (state → 422), and `allowedActions` sent to the UI.
- **Fixed in review:** a first draft had a nonsensical `ASSIGN_TO_ME` applicability check (comparing claimant id to handler id). Simplified to "claim is open".
- **Added:** 404 instead of 403 for other claimants' claims (no ID enumeration). Reserve hidden from claimant DTOs.

### 10. Scope cuts (my decisions)
- File upload, real IdP, payments, FX consolidation, SLA pause, SSE, frontend unit tests. Each is listed in ARCHITECTURE §6 with an approach.

### 11. Demo ergonomics
- Demo user ids made deterministic (`UUID.nameUUIDFromBytes`), so a browser token survives a backend restart. Before that, restarts invalidated sessions in a confusing way.

### Not yet verified (to do before the interview)
- `docker compose up` + `postgres,kafka` profiles have not been executed on this machine.
