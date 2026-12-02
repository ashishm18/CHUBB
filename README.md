# Claims Platform — Chubb APAC take-home

A motor and property claims platform for two audiences in one Angular app:

- **Claimants** report an incident against their policy, track the claim, answer requests for information, receive decisions, and can withdraw.
- **Claims staff** (handlers and managers) pick up claims from an SLA-ordered queue, assess them (reserve, notes, info requests), approve within their authority limit, decline or settle, and see team workload and outstanding liability.

| Tier | Tech |
|---|---|
| Backend | Java 21, Spring Boot 3.4, Spring Data JPA, Flyway, Spring Security (JWT resource server), Spring Kafka, springdoc OpenAPI |
| Frontend | Angular 16 (standalone components, functional interceptors/guards, lazy routes), RxJS, plain SCSS |
| Data | H2 (in-memory, PostgreSQL mode) by default; PostgreSQL 16 via the `postgres` profile |
| Messaging | Transactional outbox → Kafka (`claims.claim-events.v1`); in-process transport when Kafka isn't running |

The **[architecture document](docs/ARCHITECTURE.md)** explains every design decision. The **[AI journal](AI_JOURNAL.md)** records how AI was used.

---

## Run it locally (no Docker needed)

Prerequisites: JDK 17+ (21 recommended) and Node 18+. Maven is not required, because the wrapper downloads it.

```bash
# terminal 1 — API on http://localhost:8080 (H2 + in-process events, demo data seeded)
cd backend
./mvnw spring-boot:run          # Windows: .\mvnw.cmd spring-boot:run

# terminal 2 — UI on http://localhost:4200 (proxies /api to :8080)
cd frontend
npm install
npm start
```

Open http://localhost:4200 and use the one-click demo accounts. Every password is `password`.

| User | Role | Notes |
|---|---|---|
| `alice`, `ben`, `chen` | Claimant | Policies in AU, SG, MY, HK, NZ |
| `hannah` | Handler, APAC Motor | Approval authority 20,000 |
| `henry` | Handler, APAC Property | Approval authority 50,000 |
| `maria` | Manager | Authority 250,000; can reassign claims |

The seed contains claims in every lifecycle state, back-dated so SLA, overdue and performance figures mean something on first launch.

- API docs: http://localhost:8080/swagger-ui.html (OpenAPI JSON at `/v3/api-docs`)
- Health check: http://localhost:8080/actuator/health

### Production-like mode: PostgreSQL + Kafka

```bash
docker compose up -d                      # postgres:5432, kafka:9092, kafka-ui:8090
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=postgres,kafka
```

Kafka UI at http://localhost:8090 shows `claims.claim-events.v1`, its DLT, and the two consumer groups.

> The Kafka path is covered by an automated test against an embedded broker (`KafkaTransportIntegrationTest`). The docker-compose stack and the Postgres profile have **not** been run end to end on this machine yet (Docker wasn't running while this was built). Run it once before the walkthrough.

## Tests

```bash
cd backend && ./mvnw test     # 14 tests: state machine, HTTP workflow and authorisation, embedded-Kafka round trip
cd frontend && npm run build  # type-checks all templates (AOT)
```

## Repository layout

```
backend/                         Spring Boot service (one deployable, modular by package)
  claim/domain                   Claim aggregate + ClaimStatus state machine, activity timeline
  claim/app                      Command service (writes), query service (reads), ClaimPermissions
  claim/api                      REST controllers + DTO contract
  events/                        Outbox, relay, Kafka & in-process transports, idempotent dispatcher
  notification/                  Event consumer → in-app notifications
  exposure/                      Event consumer → liability projection + summary endpoint
  workload/                      Team workload & performance endpoint
  auth/, policy/, config/, common/, seed/
  src/main/resources/db/migration  Flyway SQL (portable H2/Postgres)
frontend/src/app
  core/                          Models (API contract), AuthService, interceptor, role guard, API + notification services
  shared/                        Status badge, claim table
  features/auth                  Login
  features/claimant              My claims, report incident          (lazy, CLAIMANT only)
  features/staff                 Worklist/queue, workload, exposure  (lazy, HANDLER/MANAGER only)
  features/claim                 Claim detail, shared by both areas; actions come from the server
docs/ARCHITECTURE.md             Decisions and trade-offs
docs/INTERVIEW_PREP.md           Walkthrough script and Q&A bank
AI_JOURNAL.md                    AI working log
docker-compose.yml               Postgres + Kafka (KRaft) + Kafka UI
```

## API at a glance

| Method & path | Who | Purpose |
|---|---|---|
| `POST /api/auth/login` | anyone | Returns a JWT (8h) |
| `GET /api/policies/mine` | claimant | Policies for the claim form |
| `POST /api/claims` | claimant | Lodge a claim (201 + Location) |
| `GET /api/claims/mine` | claimant | Own claims |
| `GET /api/claims/{id}` | owner / staff | Detail, timeline (internal entries filtered for claimants), `allowedActions` |
| `POST /api/claims/{id}/info-response` · `/withdraw` | owner | Claimant commands |
| `POST /api/claims/{id}/assign` · `/info-request` · `/notes` · `/approve` · `/reject` · `/settle`, `PUT /reserve` | staff | Handler commands |
| `GET /api/staff/claims/queue` | staff | Unassigned, earliest SLA first |
| `GET /api/staff/claims?assignee=me\|unassigned\|{id}&status=&market=&productType=&overdueOnly=&openOnly=` | staff | Search |
| `GET /api/staff/workload` | staff | Per-handler workload and 30-day performance |
| `GET /api/exposure/summary` | staff | Outstanding liability per market and product |
| `GET /api/notifications`, `POST /api/notifications/{id}/read`, `POST /api/notifications/read-all` | any | In-app notifications |

Errors are always RFC 7807 `ProblemDetail`: 400 validation, 403 not permitted, 404 not found (also used to hide other people's claims), 409 concurrent update, 422 business rule.
