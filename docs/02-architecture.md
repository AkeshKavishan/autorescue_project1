# AutoRescue — System Architecture

| | |
|---|---|
| **Document** | `docs/02-architecture.md` |
| **Version** | **1.5** (1.0 approved 2026-12-09; 1.5: M2-BE-06 documentation corrections, owner-approved 2026-12-10) |
| **Date** | 2026-12-10 |
| **Consistent with** | SRS v1.0.1 · use cases v1.0 · activity diagrams v1.0 · sequence diagrams v1.0 · plan v0.4 (decisions D1–D9) |

### Change log
| Version | Date | Change |
|---|---|---|
| 1.5 | 2026-12-10 | M2-BE-06: §5.6 lists every outbox setting as implemented (`interval`, `max-attempts`, `batch-size`, `dispatcher.enabled`); §8 describes `outbox_messages` exactly as Flyway V1 and `docs/03-database.md` §3.4 define it. No design change |
| 1.4 | 2026-12-09 | UI-5/UI-7: `catalog` module owns server-managed emergency and support contacts (public, cached endpoints; admin-managed with audit); the app bundles and caches emergency numbers for offline use |
| 1.3 | 2026-12-09 | SM-1: `admin` module orchestrates suspensions (one transaction, using `assistance` services) and the support-intervention queue; capacity trigger refuses non-approved providers (§5.2) |
| 1.2 | 2026-12-09 | §5.9: the device changing its password stays logged in; security notification (API-7, FR-AUTH-12) |
| 1.1 | 2026-12-09 | Aligned with database design v1.0: provider capacity in the safety layers (§5.2), `ReconciliationJob` (§5.4), error code `PROVIDER_AT_CAPACITY` (§5.5) |
| 1.0 | 2026-12-09 | Approved with conditions on rate limiting (§5.8), session revocation and admin security (§5.9), and provider-independent, cost-conscious hosting (§7, ADR-14) |
| 0.1 | 2026-12-09 | First draft |


> **What this document is for.** The earlier documents describe *what* AutoRescue does. This one decides *how it's built*: which programs exist, how they talk, where each piece of code lives, how data is protected, and how it runs in production. It records **every major decision with its reason and the alternatives rejected**, so that in six months you (or another developer) can understand why things are the way they are. Implementation from M2 onwards must follow this document. Changing it requires a new decision record (Section 6).

---

## 1. Architectural drivers

These are the qualities that shaped the decisions, taken from the SRS:

| # | Driver | Source | What it forces |
|---|---|---|---|
| 1 | **The rescue flow must never get stuck or double-assign** | BR-03…10, NFR-PERF-03 | Atomic state changes, a reliable scheduler, database-enforced rules |
| 2 | **Security and privacy of people and locations** | NFR-SEC-*, NFR-PRIV-*, BR-10 | Two security chains, short-lived tokens with fast revocation, private files, no personal data in logs |
| 3 | **Weak mobile signal at the roadside** | NFR-REL-03, FR-ASSIST-13 | Idempotent requests, polling and push together, small responses |
| 4 | **One developer must build and run it** | C-02 | Few moving parts: one backend, one database, no extra servers |
| 5 | **Low running cost** | C-03 | One small server, free tiers, no paid map APIs |
| 6 | **Room to grow** (countries, languages, React admin, more instances) | C-05, C-06 | Clear module boundaries, country-neutral data, nothing that blocks a second instance |

---

## 2. System context (who and what AutoRescue talks to)

```mermaid
flowchart LR
  V["Visitor / Customer<br/>(Android phone)"]
  P["Provider<br/>(Android phone)"]
  A["Admin<br/>(desktop browser)"]
  AR(("AutoRescue"))
  FCM["Firebase Cloud Messaging"]
  MAIL["Email service<br/>(chosen in M10)"]
  GM["Google Maps SDK<br/>(map tiles on the phone)"]
  PH["Phone dialler / maps app"]

  V -- "search, request help, track" --> AR
  P -- "manage business, answer offers" --> AR
  A -- "verify, moderate" --> AR
  AR -- "push notifications" --> FCM
  AR -- "password-reset emails" --> MAIL
  V -. "map display (on phone)" .-> GM
  P -. "map display (on phone)" .-> GM
  V -. "call / directions" .-> PH
  P -. "call / directions" .-> PH
```

Google Maps and the phone's dialler and maps app are used **directly by the phone**. The backend never calls a paid Google API (C-03, FR-DISC-09).

---

## 3. Containers (the programs that run)

```mermaid
flowchart TB
  subgraph PHONE["Android phone"]
    APP["Flutter app<br/>Customer + Provider UI<br/>Riverpod · go_router · dio"]
  end
  subgraph BROWSER["Admin's browser"]
    WEB["Admin pages (HTML)"]
  end
  subgraph SERVER["Server (Docker Compose, one small VPS)"]
    CADDY["Caddy<br/>HTTPS + reverse proxy"]
    subgraph BOOT["Spring Boot application (one process, Java 21)"]
      API["REST API<br/>/api/v1/**"]
      ADM["Admin website<br/>/admin/** (Thymeleaf)"]
      JOBS["Scheduled jobs<br/>offer timeouts · request expiry<br/>outbox dispatcher · retention"]
    end
    PG[("PostgreSQL 17 + PostGIS 3.5")]
    FILES[("Private file storage<br/>verification documents")]
  end
  FCM["FCM"]
  MAIL["Email service"]

  APP -- "HTTPS JSON + JWT" --> CADDY
  WEB -- "HTTPS + session cookie" --> CADDY
  CADDY --> API
  CADDY --> ADM
  API --> PG
  ADM --> PG
  JOBS --> PG
  API --> FILES
  ADM --> FILES
  JOBS --> FCM
  JOBS --> MAIL
```

| Container | Technology | Responsibility |
|---|---|---|
| Flutter app | Flutter/Dart, Android first | All customer, visitor and provider screens. Role-based navigation (D4) |
| Spring Boot application | Java 21, Spring Boot, Maven | REST API, admin website and scheduled jobs, **in one deployable** (ADR-01) |
| PostgreSQL + PostGIS | PostgreSQL 17, PostGIS 3.5 | The only data store: business data, geo queries, outbox, tokens (ADR-03) |
| Private file storage | Disk directory outside the web root (dev/MVP), S3-compatible later | Verification documents (ADR-10) |
| Caddy | Caddy web server | HTTPS certificates (automatic), forwarding to Spring Boot (ADR-14) |

---

## 4. Backend structure (inside the Spring Boot application)

### 4.1 Modules and their allowed dependencies

```mermaid
flowchart TB
  subgraph WEBL["Entry points"]
    direction LR
    REST["REST controllers<br/>(each module's api package)"]
    ADMINWEB["admin.web<br/>(Thymeleaf controllers)"]
    SCHED["Schedulers<br/>(assistance, notification, retention)"]
  end

  AUTH[auth]
  USER[user]
  CAT[catalog]
  VEH[vehicle]
  PROV[provider]
  DISC[discovery]
  ASST[assistance]
  REV[review]
  NOTIF[notification]
  ADMIN[admin]
  STOR[storage]
  COMMON["common<br/>(security, errors, time, config)"]

  REST --> AUTH & USER & VEH & PROV & DISC & ASST & REV & NOTIF
  ADMINWEB --> ADMIN
  SCHED --> ASST & NOTIF

  AUTH --> USER
  USER --> VEH & PROV & ASST
  VEH --> CAT
  PROV --> CAT
  PROV --> STOR
  DISC --> PROV
  DISC --> CAT
  ASST --> DISC
  ASST --> VEH
  ASST --> NOTIF
  REV --> ASST
  REV --> NOTIF
  PROV --> NOTIF
  ADMIN --> PROV & USER & ASST & REV & CAT & NOTIF
```

**Rules** (checked automatically by an ArchUnit test from M2, ADR-16):
1. A module uses another module **only through its public service classes** in the `application` package, never through its repositories or entities.
2. **No cycles** between modules. The arrows above are the only allowed directions.
3. `notification` depends on **no** business module. Others call it to record a notification, and it never calls back.
4. `common` depends on nothing else.
5. **Events, not calls, when a dependency would point backwards.** For example `auth` depends on `user`, so `user` must not call `auth`. When a user is deleted or their password changes, `user` publishes an in-process event (`UserSessionsInvalidated`), and `auth` listens to it and revokes the refresh tokens. The event runs inside the same transaction, so it is still all-or-nothing.

| Module | Owns (tables) | Main responsibilities | SRS |
|---|---|---|---|
| `auth` | refresh_tokens, password_reset_tokens | Login, token issue/rotation/reuse detection, password reset | FR-AUTH-* |
| `user` | users | Profile, password change, `token_version`, **account deletion orchestration** (checks active requests, hides the provider, removes vehicle data; AD-08) | FR-USER-* |
| `catalog` | vehicle_categories, fuel_types, vehicle_brands, vehicle_models, services, problem_types, problem_type_services, **emergency_contacts, support_contacts** | Reference data; per-country emergency and support contacts (public read with ETag caching; admin edits audited; never-empty rule) | FR-CAT-*, FR-ADMIN-10 |
| `vehicle` | vehicles | Customer vehicles | FR-VEH-* |
| `provider` | providers, provider_services, provider_vehicle_compatibility, provider_operating_hours, provider_verification_documents | Business profiles, availability, documents | FR-PROV-* |
| `discovery` | — (reads `provider` via PostGIS queries) | Matching, ranking, open-now | FR-DISC-*, BR-01…02 |
| `assistance` | assistance_requests, assistance_request_attempts, request_status_history | Request and attempt state machines, offer-next, timeouts | FR-ASSIST-*, BR-03…13 |
| `review` | reviews | Reviews, rating aggregates | FR-REV-* |
| `notification` | notifications, device_tokens, outbox_messages | In-app inbox, outbox, FCM and email dispatch | FR-NOTIF-* |
| `admin` | admin_audit_log | Admin use cases, audit, **suspension orchestration** (one transaction: account → offers → accepted jobs → interventions, via `assistance` services) and the **support-intervention queue** (SM-1, SM-3) | FR-ADMIN-* |
| `storage` | — (files) | Save and read private files | FR-PROV-06, NFR-SEC-07 |

> **Read-only exception:** `discovery` runs its PostGIS search query directly against the `provider` and `catalog` tables, for speed. It never writes to them. This exception is listed in the ArchUnit rules on purpose.

### 4.2 Package layout of one module

```
com.autorescue.assistance
├── api            ← REST controllers + request/response DTOs (JSON shapes)
├── application    ← services: use-case logic, transactions (the module's public face)
├── domain         ← entities, enums, state machines, domain rules (no Spring web code)
└── infra          ← Spring Data repositories, SQL queries, external clients
```

Controllers stay thin: validate input, call one application service, map the result to a DTO. **Business rules live in `application` and `domain`**, so the REST API, the admin pages and the scheduler all reuse the same rules.

---

## 5. Cross-cutting design

### 5.1 Security architecture

```mermaid
flowchart LR
  REQ["Incoming HTTPS request"] --> PATH{Path?}
  PATH -- "/api/v1/**" --> C1["Chain 1: API<br/>stateless · JWT bearer · CORS off<br/>rate limits · role + ownership checks"]
  PATH -- "/admin/**" --> C2["Chain 2: Admin<br/>session cookie (Secure, HttpOnly, SameSite)<br/>form login · CSRF · ADMIN role only"]
  PATH -- "/actuator/health" --> C3["Public health check only"]
  PATH -- "anything else" --> DENY["Denied (404)"]
```

| Threat | Control | Where |
|---|---|---|
| Stolen password database | BCrypt/Argon2 hashes, never logged | `auth`, NFR-SEC-02 |
| Stolen refresh token | Single-use rotation. **Reuse detection** revokes all of the user's refresh tokens and increases `users.token_version` | `auth`, SD-01 |
| Access token still valid after suspension, password change or theft | Each access token carries `tv` (token version). The JWT filter compares it with the user's current `token_version` (cached for at most **30 s**) and rejects older tokens | `common.security`, FR-AUTH-07 |
| Brute force, scraping public search | Rate limits per IP/device and per account. Strict on login, registration, refresh and password reset (§5.8) | `common.security`, NFR-SEC-05 |
| Seeing other users' data | Every service method checks **ownership** (for example `vehicle.ownerId == caller`). Not-yours returns `404` | All modules, NFR-SEC-04 |
| Admin page forgery | CSRF tokens on all admin forms | Chain 2 |
| Document leakage | Files outside the web root, random names, streamed only to ADMIN after checks | `storage`, NFR-SEC-07 |
| SQL injection | JPA and parameterised native queries only. No string-built SQL | All, NFR-SEC-06 |
| Location exposure | Exact location hidden until acceptance (BR-10). Coordinates never logged. Retention job (UC-43) | `assistance`, NFR-PRIV-* |
| Secrets in Git | Environment variables only. `.env` git-ignored | ADR-11, NFR-SEC-08 |

### 5.2 Atomic state transitions (no races, no duplicate assignment)

Every status change follows **one pattern**:

```sql
UPDATE assistance_request_attempts
   SET status = 'ACCEPTED', responded_at = now()
 WHERE id = :attemptId
   AND provider_id = :callerProviderId
   AND status = 'OFFERED'              -- expected current state
   AND expires_at > now();             -- still inside the deadline
-- rows updated = 1 → this caller won; 0 → someone/something else got there first → 409
```

| Safety layer | Stops |
|---|---|
| **Conditional UPDATE** (expected status in `WHERE`), inside one transaction with the follow-up writes | Accept vs. timeout vs. reject vs. cancel races. Exactly one wins (SD-06, SD-07) |
| **Optimistic locking** (`version` column on requests) | Two status updates overwriting each other (SD-08) |
| **Partial unique index:** one active request per customer | Duplicate requests under any race (BR-09) |
| **Partial unique index:** one `OFFERED` attempt per request | Two providers offered at once (BR-07) |
| **UNIQUE (request_id, provider_id)** | Offering the same provider twice (BR-07) |
| **UNIQUE (customer_id, idempotency_key)** | Duplicates from retries (FR-ASSIST-13) |
| **Capacity check** `CHECK (active_jobs <= max_concurrent_jobs)`, with `active_jobs` kept by a trigger that also refuses providers that aren't `APPROVED` | A provider being assigned more simultaneous jobs than their capacity, or **any job after suspension**, even when actions race (DB-A, SM-1) |
| **`SELECT … FOR UPDATE SKIP LOCKED`** in schedulers | Two scheduler runs (or two instances) handling the same row |

The allowed transitions themselves are defined **once**, in the `domain` package of `assistance`, as a table of *(from → to, allowed actor)*. Every change goes through it. Full table in `docs/04-request-state-machine.md` (step 8).

### 5.3 Reliable notifications: transactional outbox

```mermaid
flowchart LR
  subgraph TX["One database transaction"]
    BIZ["Business change<br/>(e.g. request ACCEPTED)"] --> N["INSERT notifications<br/>(in-app inbox)"] --> O["INSERT outbox_messages<br/>(status PENDING)"]
  end
  TX -- "COMMIT" --> D["Outbox dispatcher<br/>every ~5 s, SKIP LOCKED"]
  D --> F["FCM push"]
  D --> M["Email"]
  D -- "failure" --> R["Retry with backoff<br/>30 s, 2 min, 10 min…<br/>FAILED after max attempts"]
```

- **Never too early** (rollback removes the outbox row) and **never lost** (it waits in the database across crashes). See SD-09.
- **At-least-once delivery:** each message has an id, and the app ignores duplicates.
- **Considered and rejected:** sending pushes directly after commit (lost if the server crashes or FCM is down); a message broker such as RabbitMQ or Kafka (a whole extra server for one developer, ADR-07).

### 5.4 Scheduled jobs

| Job | Interval | What it does | Source |
|---|---|---|---|
| `OfferTimeoutJob` | 10 s | `OFFERED` attempts past their deadline → `TIMED_OUT` → offer-next | UC-40, SD-07, NFR-PERF-03 |
| `RequestExpiryJob` | 10 s | `PENDING` requests past their expiry → `EXPIRED`, open attempt `WITHDRAWN` | UC-41, SD-07 |
| `OutboxDispatcher` | 5 s | Send `PENDING` outbox messages, retry, give up after the maximum | UC-42, SD-09 |
| `ReconciliationJob` | daily, 03:30 Asia/Colombo | Compare derived provider statistics with the original records; log, audit and correct any mismatch | database §5.5 (DB-D) |
| `RetentionJob` | daily, 03:00 Asia/Colombo | Apply SRS 6.2: round old coordinates, delete old notifications, expired tokens | UC-43, NFR-PRIV-03 |

All jobs lock their rows with `FOR UPDATE SKIP LOCKED` and process small batches. They can run on more than one instance later without extra tools.

### 5.5 Errors and the API

- REST under `/api/v1`, JSON, UTC ISO-8601 times. OpenAPI generated with springdoc.
- **One error format:** RFC 9457 `ProblemDetail` with a stable `code` field.
- Codes so far: `VALIDATION_ERROR`, `RATE_LIMITED`, `EMAIL_ALREADY_REGISTERED`, `ACTIVE_REQUEST_EXISTS`, `PROVIDER_NOT_ELIGIBLE`, `PROVIDER_NOT_ACCEPTING`, and the **seven approved on 2026-12-09:** `ACCOUNT_DISABLED`, `TOKEN_EXPIRED`, `SESSION_REVOKED`, `RESET_TOKEN_INVALID`, `OFFER_NO_LONGER_AVAILABLE`, `ILLEGAL_TRANSITION`, `CANCEL_NOT_ALLOWED`, plus `PROVIDER_AT_CAPACITY` (from database decision DB-A). **All of them must appear in the API specification (M1 step 7).**

### 5.6 Configuration (all overridable with environment variables)

| Property | Default | Notes |
|---|---|---|
| `autorescue.assistance.attempt-timeout` | `PT2M` | BR-03 |
| `autorescue.assistance.request-expiry` | `PT15M` | BR-03 |
| `autorescue.assistance.max-attempts` | `5` | BR-03 |
| `autorescue.assistance.sweep-interval` | `PT10S` | NFR-PERF-03 |
| `autorescue.discovery.default-radius-km` / `max-radius-km` | `15` / `50` | FR-DISC-04 |
| `autorescue.security.access-token-ttl` | `PT15M` | NFR-SEC-03 |
| `autorescue.security.refresh-token-ttl` | `P30D` | Rotates on every use |
| `autorescue.security.token-version-cache` | `PT30S` | How fast revocation bites |
| `autorescue.auth.password-reset-ttl` | `PT30M` | FR-AUTH-08 |
| `autorescue.outbox.interval` | `PT5S` | Pause between two outbox dispatcher runs (SD-09) |
| `autorescue.outbox.max-attempts` | `8` | Sending attempts before a message becomes `FAILED`; the first try is attempt 1, then waits of 30 s, 2 min, 10 min, 30 min, 1 h, 2 h, 4 h (§5.3, SD-09) |
| `autorescue.outbox.batch-size` | `50` | Most messages one dispatcher run handles (SD-09) |
| `autorescue.outbox.dispatcher.enabled` | `true` | Runs the dispatcher as a background job; switched off only in tests that call it directly |
| `AUTORESCUE_JWT_SECRET`, `DB_PASSWORD`, `FCM_CREDENTIALS`, `MAIL_API_KEY` | **no default** | Secrets: environment only. The app refuses to start in `prod` without them |

Profiles: `dev` (local Docker database), `test` (Testcontainers), `prod`.

### 5.7 Logging and monitoring

- Structured logs with a **request id** on every line. **Never logged:** passwords, tokens, exact coordinates, document contents, full phone numbers (NFR-PRIV-02).
- Spring Boot Actuator: only `/actuator/health` is public. Other endpoints are off or internal.
- From M11: an external uptime monitor (NFR-REL-01), plus an alert if the outbox has `FAILED` messages or the scheduler stops running.

### 5.8 Rate limiting (approved conditions, 2026-12-09)

**How it works, simply:** each client (identified by IP address, plus the account or email where relevant) gets a "bucket" of allowed requests that refills over time (the *token-bucket* method). When the bucket is empty, the API answers `429 RATE_LIMITED` with a `Retry-After` header.

| Endpoint group | Key | Limit (initial values, configurable) | Why |
|---|---|---|---|
| `POST /auth/login` | IP **and** email (separately) | 5 per minute per email, 20 per minute per IP | Stops password guessing on one account and across accounts |
| `POST /auth/register` | IP | 5 per hour | Stops mass fake accounts |
| `POST /auth/refresh` | Refresh-token family | 30 per hour | Normal use is ~4 per hour |
| `POST /auth/password-reset/request` | IP **and** email | 3 per hour per email, 10 per hour per IP | Stops email flooding and probing |
| `POST /auth/password-reset/confirm` | IP | 10 per hour | Stops token guessing |
| Admin login (`/admin/login`) | IP **and** email | 5 per 15 min per email, plus 15-minute lockout after 10 failures | Admin accounts are the most valuable target |
| `POST /assistance-requests` | Account | 10 per hour | Stops prank floods (SRS 3.1 risks) |
| `GET /providers/nearby` and other public reads | IP | 60 per minute | Stops scraping of public discovery (SRS Q2) |
| Everything else (logged in) | Account | 300 per minute | Generous safety net |

**Memory safety:** buckets are kept in a size-bounded in-memory cache (Caffeine) that **evicts entries not used for 1 hour**, with a hard cap of 100,000 entries. Memory therefore can't grow without limit, and no extra cleanup job is needed.

**Ready for more servers:** the code depends only on a small `RateLimiter` interface (`tryConsume(key, policy)`). The MVP implementation is in memory. If a second server is added, a database-backed or Redis-backed implementation is plugged in (Bucket4j supports both), with **no changes to controllers or policies**. This is recorded in the backlog.

### 5.9 Session revocation and admin security (approved conditions, 2026-12-09)

| Event | Refresh tokens (mobile) | Access tokens (mobile) | Admin web sessions |
|---|---|---|---|
| **Refresh-token reuse detected** | All of the user's tokens revoked **immediately** (database update) | Stop working within **≤ 30 s** (`token_version` +1) | Invalidated **immediately** |
| **Password changed or reset** | All revoked immediately. After a *change*, the device that made it receives a fresh pair and stays logged in (API-7). A security notification is sent (FR-AUTH-12) | Stop within ≤ 30 s | Invalidated immediately |
| **Account suspended** (admin action) | All revoked immediately | Stop within ≤ 30 s | Invalidated immediately |
| **Logout** | That device's token revoked immediately | Expires naturally (≤ 15 min), and the app deletes it | That session ends |
| **Account deleted** | All revoked immediately | Stop within ≤ 30 s | Invalidated immediately |

**Why "immediately" for refresh tokens and "≤ 30 s" for access tokens:** refresh tokens are checked in the database every time they're used, so revoking them is instant. Access tokens are checked without a database lookup, for speed. Only a 30-second cache of `token_version` sits in between, which is the agreed maximum delay.

**Admin authentication is separate and stricter:**
- Admins log in **only** through the admin website (chain 2). Admin accounts **cannot** get mobile JWTs: `/api/v1/auth/login` refuses role ADMIN.
- Admin sessions are server-side, with idle timeout **30 minutes** and absolute timeout **8 hours**. The session id changes at login (prevents session fixation). Cookies are `Secure`, `HttpOnly`, `SameSite=Strict`.
- On **every** admin request, the session's `token_version` is compared with the database **without caching** (admins are few, so the cost is tiny). A suspended or password-changed admin is therefore logged out at once.
- Strict login rate limits and lockout (§5.8). Two-factor authentication for admins is recorded in the backlog as the first security upgrade after the MVP.
- Admin accounts are created only by a command-line seed in deployment, never by self-registration (FR-AUTH-06).

---

## 6. Architectural decision records (ADRs)

Each decision gives the **choice**, **why**, and **what was rejected**. These are the "major architectural decisions" to approve before implementation.

| ADR | Decision | Why | Alternatives rejected |
|---|---|---|---|
| **01** | **Modular monolith:** one Spring Boot app containing the API, admin pages and jobs | One thing to build, test, deploy and debug. Transactions across modules are simple. Fits one developer (driver 4) | Microservices: many deployments, network calls and distributed transactions, far too heavy now |
| **02** | **Package by feature** (`assistance`, `provider`…) with `api / application / domain / infra` inside | A feature's code sits together, and boundaries are visible and testable | Package by layer (all controllers together): modules blur. Full hexagonal/ports everywhere: lots of boilerplate for little gain |
| **03** | **PostgreSQL + PostGIS is the only data store.** No Redis or message broker. Rate limits in a bounded, self-cleaning in-memory cache behind a `RateLimiter` interface (§5.8) | One system to back up and operate. PostGIS does the geo search. SKIP LOCKED gives queue-like jobs | Redis for rate limits and caches: another server. The interface allows switching to a database or Redis limiter when a second server is added |
| **04** | **Two security filter chains:** stateless JWT for `/api/v1/**`, session + CSRF for `/admin/**` | Mobile apps suit tokens. Browsers suit cookies with CSRF protection. Each is the safest fit for its client | One scheme for both: either weak CSRF protection for the admin, or awkward sessions on mobile |
| **05** | **Short JWT access token (15 min, HMAC-SHA256) + opaque rotating refresh token (stored hashed) + reuse detection + `token_version` check** | Fast API checks without a database lookup each time, while revocation still takes effect within ~30 s (FR-AUTH-07, approved condition 1) | Long-lived JWTs (can't be revoked). Server sessions for mobile (state on the server, harder offline retry). RSA keys (only needed when several services verify tokens) |
| **06** | **Atomic state transitions** via conditional UPDATE + optimistic locking + partial unique indexes. Transitions defined once in the domain | Correct under any race. The database enforces the rules even if code has a bug (approved condition 3) | A state-machine library (more to learn, same result). Application-level locks (break with two instances) |
| **07** | **Transactional outbox** (`outbox_messages` table + scheduled dispatcher) for push and email | Notifications are never sent for rolled-back changes and never lost (approved condition 2) | Send right after commit (lost on crash). Message broker (extra infrastructure) |
| **08** | **Spring `@Scheduled` jobs with `SKIP LOCKED`** | Built in, simple, safe with several instances | Quartz or an external cron: unnecessary complexity |
| **09** | **Polling (~10 s) + push**, no WebSockets in the MVP | Push can fail and WebSockets drop on weak signal. Polling is simple and always correct (A-03) | WebSockets/SSE: more complex, not needed until live tracking (backlog) |
| **10** | **`StorageService` interface:** private local disk now, S3-compatible storage later | Hides where files live. Switching later doesn't touch business code | Storing files in the database (bloats backups). Public bucket URLs (leak risk) |
| **11** | **Configuration in `application.yml` + profiles; secrets only from environment variables** | No secrets in Git (NFR-SEC-08). The same build runs everywhere | Secrets in property files: they end up committed |
| **12** | **REST + JSON, `/api/v1`, RFC 9457 errors with stable codes, OpenAPI generated from code** | Simple for Flutter. The documentation stays in sync with the code. Versioned for future changes | GraphQL: extra complexity for a small API |
| **13** | **Flutter: Riverpod (state), go_router (navigation), dio (HTTP), flutter_secure_storage (tokens), feature-first folders, localisation from day one** | Popular, well-documented, testable choices (NFR-PORT-01) | BLoC (more boilerplate). Plain setState (doesn't scale to many screens) |
| **14** | **Deployment: one Linux server with Docker Compose (Caddy + app + PostgreSQL/PostGIS), daily off-site `pg_dump` backups, Flyway runs at startup. Provider-independent:** only standard Docker images, S3-compatible storage API, email behind an interface. **No hosting provider is chosen yet** | Cheapest reliable option. Automatic HTTPS. Same setup as development. Can move between providers with a backup and restore | Kubernetes (overkill). Provider-specific managed services (lock-in, higher cost). Managed database (more expensive; must support PostGIS) |
| **15** | **Structured logs + request id + Actuator health; no personal data in logs** | Enough to debug production safely (NFR-PRIV-02) | Full observability stack (Prometheus, Grafana): later, if needed |
| **16** | **Testing: JUnit 5, Testcontainers with the real `postgis/postgis:17-3.5` image, ArchUnit module rules, Flutter widget tests, CI on GitHub Actions** | Tests run against the same database as production, so geo queries and locks are really tested | H2 in-memory database: no PostGIS, different locking, false confidence |

---

## 7. Deployment view (production, M11)

```mermaid
flowchart TB
  subgraph INTERNET["Internet"]
    PHONES["Android apps"]
    ADMINB["Admin browser"]
  end
  subgraph VPS["VPS (Linux, Docker Compose)"]
    C["caddy :443<br/>automatic HTTPS"]
    A["autorescue-app<br/>Spring Boot, profile prod"]
    D[("autorescue-db<br/>postgis/postgis:17-3.5<br/>port NOT exposed")]
    V[("volume: db-data")]
    FS[("volume: private-files")]
  end
  BK[("Off-site backup storage<br/>daily pg_dump, 30 days")]
  PHONES --> C
  ADMINB --> C
  C --> A
  A --> D
  D --- V
  A --- FS
  D -. "nightly dump" .-> BK
```

- Only port **443** (and 80, redirecting to HTTPS) is open. The database is reachable only inside Docker.
- A restore from backup is tested before launch (NFR-REL-02).
- Local development uses the same image (`infra/docker-compose.dev.yml`, M0).

**Provider independence and cost (approved conditions, 2026-12-09):**
- The production setup uses **only portable building blocks**: a Linux server that can run Docker, a domain name, S3-compatible object storage (for backups, and later documents), and an email-sending service. Any mainstream VPS provider can host it, and moving is a backup plus restore.
- **No hosting provider is committed to now.** In **M11**, a comparison of suitable providers will estimate the **complete monthly cost**: server, off-site backup storage, file storage, domain name and email sending. It will be presented for your decision, with expected traffic for the Colombo launch.
- Cost-conscious defaults: a single small server (about 2 vCPU / 4 GB RAM is expected to be enough at launch, to be confirmed by load tests in M11), free automatic HTTPS (Caddy), and free tiers for FCM and email where possible.

---

## 8. Data architecture changes from these decisions

To be designed in detail in **M1 step 6 (database)**:

| Change | Reason |
|---|---|
| `users.token_version` (integer) | Fast access-token revocation (ADR-05) |
| `users.terms_version`, `users.terms_accepted_at`, `users.age_confirmed` | FR-AUTH-10 |
| `refresh_tokens.family_id`, `used_at`, `revoked_at` | Rotation and reuse detection |
| New table `password_reset_tokens` | FR-AUTH-08 |
| New table `outbox_messages` (id, channel `PUSH`/`EMAIL`, type, recipient_user_id → users (the receiving user; the message is deleted with the user; nullable in the schema, always set by `OutboxService`), notification_id → notifications (optional), payload JSONB, status `PENDING`/`SENT`/`FAILED`/`EXPIRED`, attempts, next_attempt_at, expires_at (do not send after), last_error, created_at, sent_at). Exact definition: Flyway V1 and `docs/03-database.md` §3.4 | ADR-07 |
| `assistance_requests.version`, partial unique indexes, `UNIQUE(customer_id, idempotency_key)` | ADR-06 (already in plan v0.4) |

---

## 9. Consistency matrix

| Approved item | Where it's handled in this architecture | ✅ |
|---|---|---|
| D1 one provider at a time, 2 min / 15 min / max 5 | §5.2, §5.4, §5.6 | ✅ |
| D2 Thymeleaf admin inside Spring Boot, React-ready | §3, §4.1 (`admin.web` → `admin.application`), ADR-04 | ✅ |
| D3 PostGIS in Docker | §3, §7, ADR-14, ADR-16 | ✅ |
| D4 one role per account | §5.1 role checks | ✅ |
| D5 radius-based service area | `discovery` module, §5.6 | ✅ |
| D6 MVP-A before MVP-B | Modules map to milestones (plan §7) | ✅ |
| D7 Java 21 + Maven | §3 | ✅ |
| D8 REJECTED vs EXPIRED, attempt history | §5.2, §5.4 | ✅ |
| D9 Flutter tooling at M8 | ADR-13 (decided now, installed at M8) | ✅ |
| SRS Q2 public discovery, rate-limited | §5.1 chain 1 + Bucket4j | ✅ |
| SD-01 reuse detection + approved condition 1 | §5.1, ADR-05, §8 | ✅ |
| SD-09 outbox + approved condition 2 | §5.3, ADR-07, §8 | ✅ |
| Atomic transitions, approved condition 3 | §5.2, ADR-06 | ✅ |
| Seven error codes, approved condition 4 | §5.5 (to be specified in step 7) | ✅ |
| Strict auth and reset rate limits, bounded memory, swappable limiter | §5.8 | ✅ |
| Refresh revocation immediate, access ≤ 30 s, password change and suspension end all sessions | §5.9 | ✅ |
| Admin authentication independently secured | §5.9 | ✅ |
| Provider-independent hosting, M11 cost comparison | §7, ADR-14 | ✅ |
| NFR-PERF-03 timeout within 15 s | `OfferTimeoutJob` every 10 s | ✅ |
| NFR-SEC-07 private documents | ADR-10, §5.1 | ✅ |

**Conflicts found:** none.

---

## 10. Review outcome

All three review points were **approved on 2026-12-09** with conditions, now in §5.8 (rate limiting), §5.9 (revocation and admin security) and §7 / ADR-14 (provider-independent, cost-conscious hosting, M11 cost comparison).

**Next (M1 step 6):** the database design. The final ER diagram, every table with columns, types and constraints, indexes, the Section 8 changes, and sample Colombo data.
