# AutoRescue — Project Plan & Architecture (v1.9)

> Status: **M0 ✅ completed (2026-12-08). M1 ✅ completed (2026-12-09)**: design documentation signed off with decisions R-1…R-5 (see `docs/09-m1-signoff.md`). **M2 🔄 in progress**: M2-BE-01 (Spring Boot 4.2.0 skeleton), M2-BE-02 (ArchUnit architecture rules), M2-BE-03 (standard error format) and M2-DB-01 (Flyway migrations V1 + V2) and M2-DB-02 (all M1 database tests automated; one schema defect found and fixed by V3) done; M2-BE-04 (OpenAPI documentation with springdoc + contract test against `openapi.yaml`) done; M2-BE-05 (profiles, `.env` loading, health check; local database migrated to V3) done; M2-BE-06 (transactional outbox and dispatcher skeleton) done; next M2-OPS-01. Task-level progress: `docs/07-dev-backlog.md` → Progress.
> This file is the living source of truth. When a requirement changes, update it here first.
> Last updated: 2026-12-09

### Change log
| Version | Date | Change |
|---|---|---|
| v0.1 | 2026-12-08 | Initial plan |
| v1.9 | 2026-12-10 | M2-BE-06 done: transactional outbox (`OutboxService.enqueue`, caller's transaction required) and 5 s dispatcher skeleton with `SKIP LOCKED`, approved retries (30 s … 4 h, `FAILED` after attempt 8), expiry, no channels yet (senders arrive in M10). Existing `outbox_messages` table, no new migration, `JdbcClient` (no JPA). 222 tests, 0 failures, 0 errors, 0 skipped |
| v1.8 | 2026-12-10 | M2-BE-05 done: profiles (shared safe defaults; dev reads git-ignored `infra/.env`; test = Testcontainers in code; prod takes `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` only from the environment and refuses to start without them). Actuator: only public `/actuator/health`, UP only with a working database. gitleaks: no leaks. 185 tests, 0 failures, 0 errors, 0 skipped. First local run (after a verified backup): Flyway applied V1–V3 to `autorescue-db`, health UP with database |
| v1.7 | 2026-12-10 | M2-BE-04 done: springdoc-openapi 3.2.1 (built on Spring Boot 4.2.0). Generated document `/v3/api-docs` + approved contract `/api-contract/openapi.yaml` in one Swagger UI, off by default and on in the dev profile (`application-dev.yml`). Contract test: every implemented endpoint must match `openapi.yaml`, proven by a fake-controller self-test. Swagger UI files under `/webjars/swagger-ui/` also hidden by default. 164 tests, 0 failures, 0 errors, 0 skipped |
| v1.6 | 2026-12-10 | M2-DB-02 complete: all M1 database tests (1–47 + UI-7) automated with JUnit + Testcontainers on the real migrations, plus DB-12a, DB-45a and a CHECK-length guard; 142 tests, 0 failures, 0 errors, 0 skipped. Java suspension and anonymisation flows are tested again in M9-REQ-06 and M11-PRV-01; CI run in M2-OPS-01. IDE run configurations added (`.run/`) |
| v1.5 | 2026-12-10 | M2-DB-02 batch A: 32 automated database tests (M1 tests 1–14, 16, 19, UI-7, guards); 108/108 green. Found `doc_type varchar(20)` too short for `BUSINESS_REGISTRATION`: fixed by Flyway V3 (`varchar(30)`), draft and database doc v1.4 updated |
| v1.4 | 2026-12-09 | M2-DB-01 done: Flyway V1 (complete approved structure, 26 tables) and V2 (Sri Lanka emergency numbers), tested on temporary PostGIS 17-3.5 databases; schema equals the approved draft (0 differences); 76/76 tests green. Docker Desktop must be running for `mvnw verify` |
| v1.3 | 2026-12-09 | M2-BE-03 done: one RFC 9457 error format with the 31 approved codes (`common.error`), checked against `openapi.yaml` by the build; validation starter added; 67/67 tests green. Spring Framework resolved by Boot 4.2.0: 7.1.0 |
| v1.2 | 2026-12-09 | M2-BE-02 done: ArchUnit 1.5.1 enforces architecture §4.1–4.2 (module arrows, application-only access, no cycles, layer direction, no web code in domain), proven by 6 planted violations; 15/15 tests green, plus 2 guard checks added in review |
| v1.1 | 2026-12-09 | M2 started. **D10: Spring Boot 4.2.0** (replaces the backlog's "Spring Boot 3": 3.5 left free support on 30 Jun 2026). M2-BE-01 done: backend skeleton with 11 feature modules + `common`, 4 tests green |
| v1.0 | 2026-12-09 | **M1 completed.** R-1: full scope kept, planning estimate **28–31 weeks** at ~17.5 h/week (548 task hours). R-2/R-3: design system, mockups and logo approved subject to a final visual and branding review in M8. R-4: SRS 1.0.5 and backlog 1.1 (79 tasks with priorities) approved. R-5: M2 starts after sign-off and a confirmed push. Sign-off report: `docs/09-m1-signoff.md` |
| v0.9 | 2026-12-09 | M1 steps 9–10 done, waiting for final M1 approval: UI v1.0 (UI-1…UI-7 applied), design system, logo, 18 clickable mockups + dark/offline boards, emergency-journey test (22 scenarios, 3 gaps fixed), development backlog M2–M12 (79 tasks, ~548 h). SRS v1.0.5, architecture v1.4, database v1.2, API v1.2 (emergency and support contacts). Review package: `docs/08-m1-review.md` |
| v0.8 | 2026-12-09 | State machines v1.0 approved (SM-1…SM-5 with conditions): suspension handling with replacement requests and support interventions, no backward steps, provider-only completion. Database v1.1, API v1.1, SRS v1.0.4, architecture v1.3 aligned; 47 database tests incl. suspension-versus-acceptance races |
| v0.7 | 2026-12-09 | API specification v1.0 approved (API-1…API-7 with conditions): 43 paths / 50 operations (plan's 40 paths + 3 new), 31 error codes (8 approved + 23 supporting), roles and SRS links on every operation, 0 lint warnings. SRS v1.0.3 (FR-AUTH-12, FR-REV-05), architecture v1.2. Step 8 state machines drafted. **The endpoint table in §6A is superseded by `docs/05-api/`** |
| v0.6 | 2026-12-09 | Database design v1.0 approved (DB-A…DB-G with conditions): provider job capacity, trigger-maintained statistics with nightly reconciliation, data classification and retention policy, account anonymisation. SRS v1.0.2, architecture v1.1, sequence diagrams v1.1 aligned. New error code `PROVIDER_AT_CAPACITY` |
| v0.5 | 2026-12-09 | M1 steps 1–5 approved (SRS v1.0.1, use cases, activity and sequence diagrams v1.0, architecture v1.0). Step 6 database design drafted. Sections 5 and 6 of this plan are now superseded in detail by `docs/02-architecture.md` and `docs/03-database.md` |
| v0.4 | 2026-12-08 | SRS v1.0 decisions applied to the API: public (rate-limited) discovery endpoints, password-reset endpoints, age/terms confirmation at registration. Launch district: Colombo. New `docs/uml/` folder for use-case, activity and sequence diagrams |
| v0.3 | 2026-12-08 | M0 verified (Java 21.0.13, Git 2.56.1, Docker Desktop 4.102 / Compose v5.8, PostgreSQL 17 + PostGIS 3.5.2, persistence tested). D9: Flutter/Android toolchain setup moved to the start of M8 |
| v0.2 | 2026-12-08 | D1–D8 confirmed: sequential provider attempts (2-min configurable timeout, auto-fallback), request-level EXPIRED vs attempt-level TIMED_OUT, `assistance_request_attempts` table, Maven + Java 21, Thymeleaf admin, API summary added |

---

## 1. My understanding of AutoRescue

AutoRescue is a **two-sided marketplace** that connects stranded or worried vehicle owners with service providers who can **actually help their specific vehicle, for their specific problem, near where they are**.

The core value is not "show the nearest garage". It is to **filter by real capability**: verified, offers this service, supports this vehicle category and powertrain, currently accepting work, and covers this location. Then rank the results honestly.

There are two main user journeys:

| Journey | Urgency | What success looks like |
|---|---|---|
| **Garage discovery** | Low/medium (planning a repair) | User finds a capable, well-rated garage and calls or visits it |
| **Emergency assistance** | High (stranded at the roadside) | User sends a request; a provider accepts it quickly; the user can see progress until the job is done |

Three roles share one backend: **Customer**, **Provider** (garage, mobile mechanic, towing, battery, tyre, other) and **Admin**. In the MVP, one Flutter app serves customers and providers with role-based navigation. Admin work happens in a small web dashboard.

The initial market is Sri Lanka. The data model must already allow other countries, currencies, languages and time zones, without building those features yet.

---

## 2. Technology stack evaluation

**Verdict: the stack is appropriate.** I recommend keeping it with five adjustments.

| Layer | Your choice | Assessment | Recommendation |
|---|---|---|---|
| Mobile | Flutter + Dart | ✅ Excellent fit. One codebase, Android first, iOS later, mature map and location plugins | Keep. Use **Riverpod** (state), **go_router** (navigation), **dio** (HTTP), **flutter_secure_storage** (tokens) |
| Backend | Java + Spring Boot, modular monolith | ✅ Strong fit. A modular monolith is the right call for a solo developer | **Confirmed: Java 21 + Spring Boot + Maven** (with the Maven Wrapper `mvnw`, so no separate Maven install is needed). Package **by feature**, not by layer |
| Database | PostgreSQL + PostGIS | ✅ The correct choice. Geo queries become one indexed SQL query | Keep. Use the `geography(Point,4326)` type and **Hibernate Spatial**. Run Flyway migrations from day one |
| Auth | Spring Security | ✅ | Use a short-lived **JWT access token** (≈15 min) plus an **opaque refresh token**. Store refresh tokens hashed in the database and rotate them on each use. Hash passwords with BCrypt or Argon2 |
| Maps | Google Maps Platform | ⚠️ Fine, but watch costs | Use only the **Maps SDK for Android** in the MVP. Avoid Places, Directions and Distance Matrix (these are billed per request) until they are needed. Compute distance in PostGIS. `flutter_map` with OpenStreetMap is the fallback if costs become a problem |
| Push | Firebase Cloud Messaging | ✅ | Keep, but treat push as **best-effort**. The request status screen must also **poll** the API |
| Admin | React dashboard | ⚠️ A second frontend codebase is costly for one person | **Confirmed:** server-rendered **Thymeleaf** pages inside Spring Boot under `/admin/**`. Admin business logic lives in normal service classes, never in the Thymeleaf controllers, so a React dashboard can later call new `/api/v1/admin/**` endpoints that reuse the same services |
| Local DB | Native PostgreSQL install | ⚠️ PostGIS setup on Windows is fiddly | **Confirmed:** PostgreSQL 17 + PostGIS 3.5 in **Docker Compose** (`infra/docker-compose.dev.yml`) |
| API docs | OpenAPI/Swagger | ✅ | Generate it from code with **springdoc-openapi**, so it never goes out of date |
| Testing | — | Add | **JUnit 5 + Testcontainers** (tests run against a real PostGIS database, not mocks). Use Flutter widget tests for the UI |
| Hosting | — | Decide later (M11) | A single small VPS running Docker Compose (API + Postgres/PostGIS + Caddy for automatic HTTPS) is the cheapest. A managed database is easier to operate, but **confirm PostGIS support** before choosing a provider |

> ⚠️ **Environment finding:** My attempt to run a shell on your computer failed because **hardware virtualization appears to be turned off** in your BIOS/UEFI. Docker Desktop (WSL 2) and the fast Android emulator **both require it**. Enabling it is part of the first task.

---

## 3. Missing requirements and technical risks

### 3.1 Business and product risks (the biggest ones)

1. **Cold start (no providers, no value).** A marketplace with an empty map is useless. *Mitigation:* launch in **one district first** (for example Colombo or Gampaha). Personally onboard 20–40 providers before the public release. Let admins help providers fill in profiles.
2. **Provider response reliability.** Garages may not watch an app. *Mitigation:* show a **Call** button on every provider card and request screen. Phone calls are the normal channel in Sri Lanka. Requests time out after a set period (proposal: 10 minutes), and the user is then offered the next provider.
3. **Request routing model (D1, confirmed).** A request is offered to **one provider at a time**. The customer's selected provider gets the first offer. If that provider rejects or doesn't respond within the **attempt timeout (2 minutes, configurable)**, the system automatically offers it to the next eligible provider. It never offers to two providers at once. Every offer is recorded as an **attempt** (Section 5).
4. **Fake or prank requests.** Allow only **one active request per customer** (enforced in the database), rate-limit creation, and let providers report abuse. Phone OTP verification is a later option (SMS costs money).
5. **Accidents and personal safety.** For accidents with injuries, the app must point users to **emergency services first** (Sri Lanka: Police 119, Suwa Seriya ambulance 1990). Verify these numbers before release. Show "move to a safe place; don't attempt repairs in traffic" guidance on the emergency screens.
6. **Honest ETA.** The MVP has no live traffic data. Show **straight-line distance** and an "approx." label, never a promised arrival time.

### 3.2 Requirements missing from the brief

| Missing item | Why it matters | Proposed MVP handling |
|---|---|---|
| Location privacy towards providers | A provider shouldn't get a customer's exact location before committing to the job | Before acceptance, show the **distance and area** only. Reveal the **exact pin and phone number after acceptance** |
| Vehicle data snapshot on requests | Editing or deleting a vehicle must not rewrite history | Store a `vehicle_snapshot` (JSON) on each request |
| Device token storage | FCM needs each device's token | `device_tokens` table |
| Refresh token storage | Logout and revocation, required for secure refresh | `refresh_tokens` table (hashed) |
| Problem → service mapping | The user picks "flat tyre"; matching needs "tyre repair" | `problem_types` + `problem_type_services` |
| Provider time zone | Correct operating hours when you expand abroad | `providers.time_zone` (default `Asia/Colombo`). Store all timestamps in UTC |
| Admin audit trail | Accountability for approvals and suspensions | `admin_audit_log` table |
| Account deletion | Google Play requires both in-app and web-based deletion | Soft-delete plus anonymisation; history needed for others is kept |
| Legal | Sri Lanka's **Personal Data Protection Act No. 9 of 2022** | Privacy policy, data-retention rules, consent. Review its obligations before launch (I'm not a lawyer) |
| Vehicle model data | Sri Lanka has many reconditioned Japanese imports and long-tail models | Seed common brands and models, and allow a free-text "Other model" |
| Poor connectivity at the roadside | Requests must survive weak signal | Idempotency key on request creation, retries, and clear offline states |

### 3.3 Technical risks

| Risk | Mitigation |
|---|---|
| Two providers or two clicks accept the same request | Optimistic locking (`version` column) plus a conditional `UPDATE … WHERE status='PENDING'` |
| Duplicate requests from a double-tap | Partial unique index (one active request per customer) and a client idempotency key |
| Push not delivered | Polling on active-request screens; `notifications` table as the in-app inbox |
| Google Maps bill surprises | Use the Maps SDK only, restrict API keys to the app's package and SHA-1, set budget alerts |
| Verification documents leaking | Private storage that is never publicly served; downloads only through authenticated admin endpoints |
| Scope creep | Freeze the MVP scope (Section 4). Every new idea goes to a `BACKLOG.md` file |
| Flutter tooling and paths with spaces | Put the Flutter SDK and the repo in paths **without spaces** (for example `D:\dev\…`) |

---

## 4. Refined MVP scope (one developer)

I split the MVP into **two internal releases**. Each one is complete and testable on its own, so you get a working product early.

### MVP-A — "Discovery" (first usable product)
- Customer: register, log in, log out; view and edit profile; add, edit and delete vehicles (category + powertrain + brand/model).
- Customer: find providers by vehicle + service + current location; **list view + map view**; filter by service; sort by recommended or by distance; provider details page with services, supported vehicles, hours, rating summary, **Call** and **Directions** (opens Google Maps externally, at no API cost).
- Provider: register a provider account; create a business profile (type, location pin, radius, phone); choose services, vehicle compatibility and weekly hours; turn "accepting requests" on or off; see verification status.
- Provider: upload verification documents.
- Admin (Thymeleaf): log in, review providers, view documents, approve or reject, suspend users and providers.

### MVP-B — "Assistance" (completes the MVP)
- Customer: emergency flow (vehicle → problem → description → confirm location → choose provider → send).
- Provider: incoming offers with a visible countdown, accept or reject, status updates (`ON_THE_WAY → ARRIVED → IN_PROGRESS → COMPLETED`), job history.
- Sequential provider attempts with a 2-minute attempt timeout and automatic fallback to the next eligible provider; overall request expiry (`EXPIRED`); full request and attempt history; cancellation rules; one-active-request rule.
- FCM push plus in-app notifications list; polling fallback.
- Customer: request history; **rating + review after completion** (one per request).
- Admin: request monitor, and hiding inappropriate reviews.
- Account deletion (in app plus a web page), privacy policy, and safety guidance.

### Explicitly **deferred** (in `BACKLOG.md`)
Payments, live tracking, broadcast requests, AI classification, polygon service areas, complaints workflow (use a support email in the MVP), review reporting by users, multi-staff provider accounts, Sinhala/Tamil UI (but **all strings go through Flutter localization from day one**), a React admin, analytics dashboards, OTP phone verification, and a separate provider app.

### Confirmed simplifications
- **One account = exactly one role** (CUSTOMER, PROVIDER or ADMIN), enforced with Spring Security role-based access control (D4). A provider who also needs help registers a second account.
- **Service area = registered location + configurable radius** (`providers.service_radius_km`), searched with PostGIS (D5). The `service_areas` polygon table is designed but created later.
- **Onboarding = 1–3 simple screens**, not a full carousel.

---

## 5. High-level architecture

```mermaid
flowchart LR
  subgraph Clients
    APP["Flutter App (Android first)<br/>Customer UI + Provider UI<br/>role-based navigation"]
    ADMIN["Admin Web (Thymeleaf)<br/>served by the backend"]
  end

  subgraph Backend["Spring Boot, Java 21, Maven - Modular Monolith"]
    SEC["Security<br/>Chain 1: /api/v1/** stateless JWT + RBAC + rate limits<br/>Chain 2: /admin/** session login + CSRF (ADMIN only)"]
    AUTH[auth]
    USER[user]
    VEH[vehicle + catalog]
    PROV[provider]
    SRV[service catalog]
    SEARCH["discovery<br/>(PostGIS search + ranking)"]
    REQ["assistance<br/>(request state machine +<br/>provider attempts)"]
    SCHED["assistance scheduler<br/>every ~10 s: attempt timeouts,<br/>auto-fallback, request expiry"]
    REV[review]
    NOTIF[notification]
    ADM["admin<br/>(Thymeleaf controllers call admin services)"]
    FILES["file storage<br/>(private)"]
  end

  DB[("PostgreSQL + PostGIS<br/>Flyway migrations")]
  FCM["Firebase Cloud Messaging"]
  GMAPS["Google Maps SDK<br/>(map tiles on device)"]
  STORE[("Private file storage<br/>disk / S3-compatible")]

  APP -- "HTTPS JSON + JWT" --> SEC
  ADMIN -- "HTTPS session" --> SEC
  SEC --> AUTH & USER & VEH & PROV & SRV & SEARCH & REQ & REV & NOTIF & ADM
  AUTH & USER & VEH & PROV & SRV & SEARCH & REQ & REV & NOTIF & ADM --> DB
  SCHED --> REQ
  REQ -- "offer / status changed events" --> NOTIF
  NOTIF -- "push" --> FCM
  FCM -- "push" --> APP
  APP -- "render map" --> GMAPS
  PROV & ADM --> FILES --> STORE
```

### Backend module rules (kept simple)
- Each module is a package: `com.autorescue.<module>` containing `api` (controllers, DTOs), `domain` (entities, enums), `application` (services), and `infra` (repositories, external clients).
- Modules talk through **service interfaces or Spring application events**, never by reaching into another module's repositories. Example: `assistance` publishes `RequestStatusChanged`, and `notification` listens for it.
- Cross-cutting code lives in `common`: error handling (RFC 9457 `ProblemDetail`, the successor to RFC 7807), validation, security, and time handling.
- **Admin is React-ready:** Thymeleaf controllers in `admin/web` only call services in `admin/application`. A future React dashboard gets `admin/api` REST controllers that call the same services, with no business logic rewritten.

### Request lifecycle: two levels (D1 + D8)

An assistance request has **two separate state machines**. Keeping them apart is what lets us tell "this provider didn't answer" from "the whole request ran out of time".

| Level | Table | Question it answers |
|---|---|---|
| **Request** | `assistance_requests` (+ `request_status_history`) | "What is happening with the customer's breakdown?" |
| **Attempt** | `assistance_request_attempts` | "Which provider was offered this request, when, and what did they do?" |

**Configuration** (`application.yml`, overridable with environment variables):

| Property | Default | Meaning |
|---|---|---|
| `autorescue.assistance.attempt-timeout` | `PT2M` (2 min) | How long one provider has to accept or reject an offer |
| `autorescue.assistance.request-expiry` | `PT15M` (15 min) | Overall time a request may stay `PENDING` before it becomes `EXPIRED` |
| `autorescue.assistance.max-attempts` | `5` | Maximum providers offered per request |
| `autorescue.assistance.sweep-interval` | `PT10S` | How often the scheduler checks for timed-out attempts and expired requests |

#### Attempt-level states (one row per provider offered)

```mermaid
stateDiagram-v2
  [*] --> OFFERED: system offers request to provider N
  OFFERED --> ACCEPTED: provider accepts within timeout
  OFFERED --> REJECTED: provider rejects (optional reason)
  OFFERED --> TIMED_OUT: no response within attempt timeout (system)
  OFFERED --> WITHDRAWN: request cancelled or expired while this offer was open (system)
  ACCEPTED --> [*]
  REJECTED --> [*]
  TIMED_OUT --> [*]
  WITHDRAWN --> [*]
```

#### Request-level states

```mermaid
stateDiagram-v2
  [*] --> PENDING: customer creates, attempt 1 offered to the selected provider
  PENDING --> PENDING: attempt rejected or timed out, next eligible provider offered
  PENDING --> ACCEPTED: current provider accepts
  PENDING --> REJECTED: no eligible provider left, or max attempts reached
  PENDING --> EXPIRED: overall request expiry reached without acceptance
  PENDING --> CANCELLED: customer cancels
  ACCEPTED --> ON_THE_WAY: provider
  ACCEPTED --> IN_PROGRESS: provider (workshop job, customer brings vehicle)
  ACCEPTED --> CANCELLED: customer or provider, reason required
  ON_THE_WAY --> ARRIVED: provider
  ON_THE_WAY --> CANCELLED: customer or provider, reason required
  ARRIVED --> IN_PROGRESS: provider
  IN_PROGRESS --> COMPLETED: provider
  REJECTED --> [*]
  EXPIRED --> [*]
  CANCELLED --> [*]
  COMPLETED --> [*]
```

**Meaning of the end states for a request that was never accepted.** This is my interpretation of D8; please flag it if you see it differently:
- **EXPIRED:** the overall request expiry (15 min) passed with no acceptance. Any open offer is marked `WITHDRAWN`.
- **REJECTED:** before expiry, **no eligible provider was left to offer**. Either every eligible provider rejected or timed out, or `max-attempts` was reached. The customer is shown alternatives straight away: call a provider directly, widen the search radius, or try again.
- A single provider's rejection or timeout **never** ends the request by itself. It only ends that **attempt**.

#### Automatic fallback algorithm
1. **Create:** the customer selects a provider. The request is created as `PENDING` with `expires_at = now + request-expiry`. Attempt #1 (`OFFERED`, `selection = CUSTOMER_SELECTED`, `expires_at = now + attempt-timeout`) goes to that provider, and a push notification is sent.
2. **Provider rejects**, or the **scheduler finds the attempt past its `expires_at`** (marks it `TIMED_OUT`) → `offerNext(request)`:
   - If `request.expires_at` has passed → request `EXPIRED`.
   - Else if `attempt_count ≥ max-attempts` → request `REJECTED`.
   - Else **re-run the matching search now** (so current availability is used), **excluding every provider already attempted**. If a candidate is found → a new `OFFERED` attempt (`selection = AUTO_NEXT`) and the customer is notified "Contacting another provider…". If none is found → request `REJECTED`.
   - The **attempt expiry is capped at the request expiry**, so an offer never outlives the request.
3. **Provider accepts:** in one transaction, mark the attempt `ACCEPTED` only `WHERE status='OFFERED' AND expires_at > now()`, then set `assigned_provider_id` and the request status `ACCEPTED` (optimistic lock on `version`). If zero rows are updated, the offer had already timed out or been withdrawn → `409 Conflict`.
4. **Customer cancels while PENDING:** the open attempt becomes `WITHDRAWN` and the request `CANCELLED`.

**Concurrency safety:** the scheduler locks due rows with `SELECT … FOR UPDATE SKIP LOCKED`. A partial unique index allows **at most one `OFFERED` attempt per request**, and `UNIQUE(request_id, provider_id)` stops the same provider being offered twice. One backend instance is enough for the MVP, and these rules stay correct if a second one is added later.

**Customer-facing transparency:** when sending, the customer sees: "If [Provider] doesn't respond within 2 minutes, we'll automatically contact the next best match." While waiting, they see "Contacting provider 2 of up to 5". The names of providers who declined are **not** shown to the customer. Admins see the full attempt history.

**History:** every request status change is written to `request_status_history`, and every offer and its outcome is written to `assistance_request_attempts`. Together they reconstruct the full timeline. Rules are finalised with tests in `docs/04-request-state-machine.md` at M9.

### Matching and ranking (MVP, transparent)
1. **Hard filters (SQL):** provider `APPROVED`, not suspended, offers the service, compatible with the vehicle category (+ powertrain where relevant), `ST_DWithin(provider.location, user_point, min(search_radius, provider.service_radius))`. For emergency requests, the provider must also be `accepting_requests = true` and open now (or 24h).
2. **Score (Java, explainable):** `score = 0.55·distanceScore + 0.30·ratingScore + 0.15·reliabilityScore`. `distanceScore = 1 − d/radius`. `ratingScore` uses a Bayesian average so a single 5★ review doesn't outrank 50 reviews at 4.6★. `reliabilityScore` = accepted ÷ (accepted + rejected + timed-out **attempts**), neutral (0.5) until a provider has 5 attempts. Attempts are counted, not requests, so a provider is measured only on offers they actually received.
3. The UI shows **why** a provider appears ("2.4 km · Tyre repair · Supports motorcycles").

---

## 6. Database ER diagram (refined)

```mermaid
erDiagram
  users ||--o{ vehicles : owns
  users ||--o{ refresh_tokens : has
  users ||--o{ device_tokens : registers
  users ||--o| providers : "operates (provider role)"
  users ||--o{ assistance_requests : "creates (customer)"
  users ||--o{ notifications : receives
  users ||--o{ admin_audit_log : "performs (admin)"

  vehicle_categories ||--o{ vehicles : classifies
  fuel_types ||--o{ vehicles : powers
  vehicle_brands ||--o{ vehicle_models : makes
  vehicle_brands ||--o{ vehicles : brand
  vehicle_models |o--o{ vehicles : model

  providers ||--o{ provider_services : offers
  services ||--o{ provider_services : "offered by"
  providers ||--o{ provider_vehicle_compatibility : supports
  vehicle_categories ||--o{ provider_vehicle_compatibility : "supported in"
  fuel_types |o--o{ provider_vehicle_compatibility : "optional powertrain"
  providers ||--o{ provider_operating_hours : opens
  providers ||--o{ provider_verification_documents : submits
  providers |o--o{ assistance_requests : "assigned to (after acceptance)"
  assistance_requests ||--|{ assistance_request_attempts : "offered via"
  providers ||--o{ assistance_request_attempts : "receives offer"

  problem_types ||--o{ problem_type_services : "needs"
  services ||--o{ problem_type_services : "solves"
  problem_types ||--o{ assistance_requests : describes
  services ||--o{ assistance_requests : "requested service"
  vehicles ||--o{ assistance_requests : "involved in"
  assistance_requests ||--o{ request_status_history : logs
  assistance_requests ||--o| reviews : "reviewed by"
  providers ||--o{ reviews : rated

  users {
    uuid id PK
    varchar full_name
    citext email UK
    varchar phone
    varchar password_hash
    varchar role "CUSTOMER|PROVIDER|ADMIN"
    varchar status "ACTIVE|SUSPENDED|DELETED"
    char country_code "ISO 3166-1, default LK"
    varchar locale "en, si, ta"
    timestamptz created_at
    timestamptz updated_at
    timestamptz deleted_at
  }
  refresh_tokens {
    uuid id PK
    uuid user_id FK
    varchar token_hash UK
    timestamptz expires_at
    timestamptz revoked_at
    uuid replaced_by_id
    timestamptz created_at
  }
  device_tokens {
    uuid id PK
    uuid user_id FK
    varchar fcm_token UK
    varchar platform
    timestamptz last_seen_at
  }
  vehicle_categories {
    smallint id PK
    varchar code UK "CAR, MOTORCYCLE, THREE_WHEELER, VAN, LORRY, BUS"
    varchar name
    boolean active
    smallint sort_order
  }
  fuel_types {
    smallint id PK
    varchar code UK "PETROL, DIESEL, HYBRID, PLUG_IN_HYBRID, ELECTRIC, LPG_CNG"
    varchar name
  }
  vehicle_brands {
    integer id PK
    varchar name UK
  }
  vehicle_models {
    integer id PK
    integer brand_id FK
    smallint category_id FK
    varchar name "UK(brand_id,name)"
  }
  vehicles {
    uuid id PK
    uuid owner_user_id FK
    smallint category_id FK
    smallint fuel_type_id FK
    integer brand_id FK
    integer model_id FK "nullable"
    varchar model_other "if model not listed"
    smallint manufacture_year
    varchar registration_number "optional"
    varchar transmission "MANUAL|AUTOMATIC|OTHER, nullable"
    varchar nickname
    text notes
    timestamptz created_at
    timestamptz updated_at
    timestamptz deleted_at
  }
  providers {
    uuid id PK
    uuid owner_user_id FK "UK"
    varchar business_name
    varchar provider_type "GARAGE|MOBILE_MECHANIC|TOWING|BATTERY|TYRE|OTHER"
    text description
    varchar phone
    varchar address_line
    varchar city
    varchar district
    char country_code
    geography location "Point 4326, GIST index"
    numeric service_radius_km
    boolean offers_roadside
    boolean accepting_requests
    varchar verification_status "DRAFT|PENDING|APPROVED|REJECTED|SUSPENDED"
    varchar time_zone "Asia/Colombo"
    numeric rating_avg
    integer rating_count
    timestamptz created_at
    timestamptz updated_at
  }
  services {
    smallint id PK
    varchar code UK
    varchar name
    boolean is_roadside
    boolean active
  }
  provider_services {
    uuid provider_id PK, FK
    smallint service_id PK, FK
    timestamptz created_at
  }
  provider_vehicle_compatibility {
    bigint id PK
    uuid provider_id FK
    smallint category_id FK
    smallint fuel_type_id FK "NULL = all powertrains"
  }
  provider_operating_hours {
    bigint id PK
    uuid provider_id FK
    smallint day_of_week "1-7 ISO"
    time opens_at
    time closes_at
    boolean open_24h
  }
  provider_verification_documents {
    uuid id PK
    uuid provider_id FK
    varchar doc_type "BUSINESS_REG|NIC|OTHER"
    varchar storage_key
    varchar original_filename
    varchar content_type
    bigint size_bytes
    varchar status "PENDING|ACCEPTED|REJECTED"
    uuid reviewed_by FK
    timestamptz reviewed_at
    text rejection_reason
    timestamptz created_at
  }
  problem_types {
    smallint id PK
    varchar code UK
    varchar name
    boolean is_emergency
  }
  problem_type_services {
    smallint problem_type_id PK, FK
    smallint service_id PK, FK
  }
  assistance_requests {
    uuid id PK
    uuid customer_user_id FK
    uuid selected_provider_id FK "customer's first choice"
    uuid assigned_provider_id FK "NULL until accepted"
    boolean auto_fallback "default true"
    smallint attempt_count
    varchar close_reason "e.g. NO_ELIGIBLE_PROVIDER, MAX_ATTEMPTS"
    uuid vehicle_id FK
    jsonb vehicle_snapshot
    smallint problem_type_id FK
    smallint service_id FK
    text description
    geography location "Point 4326"
    integer location_accuracy_m
    varchar location_note
    numeric distance_km_at_request
    varchar status "PENDING|ACCEPTED|ON_THE_WAY|ARRIVED|IN_PROGRESS|COMPLETED|REJECTED|EXPIRED|CANCELLED"
    varchar idempotency_key "UK(customer, key)"
    timestamptz expires_at "overall request expiry"
    timestamptz accepted_at
    timestamptz closed_at
    text cancel_reason
    integer version "optimistic lock"
    timestamptz created_at
    timestamptz updated_at
  }
  assistance_request_attempts {
    uuid id PK
    uuid request_id FK
    uuid provider_id FK "UK(request_id, provider_id)"
    smallint attempt_no "UK(request_id, attempt_no)"
    varchar status "OFFERED|ACCEPTED|REJECTED|TIMED_OUT|WITHDRAWN"
    varchar selection "CUSTOMER_SELECTED|AUTO_NEXT"
    numeric distance_km
    numeric rank_score
    timestamptz offered_at
    timestamptz expires_at "attempt timeout, capped at request expiry"
    timestamptz responded_at
    text reject_reason
  }
  request_status_history {
    bigint id PK
    uuid request_id FK
    varchar from_status
    varchar to_status
    uuid changed_by_user_id FK "NULL = system"
    text reason
    timestamptz created_at
  }
  reviews {
    uuid id PK
    uuid request_id FK "UK - one per request"
    uuid provider_id FK
    uuid customer_user_id FK
    smallint rating "CHECK 1-5"
    text comment
    varchar status "VISIBLE|HIDDEN"
    timestamptz created_at
    timestamptz updated_at
  }
  notifications {
    uuid id PK
    uuid user_id FK
    varchar type
    varchar title
    varchar body
    jsonb data
    timestamptz read_at
    timestamptz created_at
  }
  admin_audit_log {
    bigint id PK
    uuid admin_user_id FK
    varchar action
    varchar target_type
    varchar target_id
    jsonb details
    timestamptz created_at
  }
```

### Key design decisions
- **Category and powertrain are separate.** "Electric" is a `fuel_type`, so an *electric van* = `VAN` + `ELECTRIC`. "Electric vehicles" in the UI is a filter, not a category. Provider compatibility rows can say "supports VANs of all powertrains" (`fuel_type_id NULL`) or "supports ELECTRIC CARs only". The unique constraint uses `NULLS NOT DISTINCT` (PostgreSQL 15+).
- **UUID primary keys** for user-facing entities (no guessable IDs in URLs). Small integer keys for lookup tables.
- **`geography(Point,4326)`** stores latitude/longitude. Distances come back in metres with no projection maths. A **GIST index** makes radius queries fast.
- **Deletion rules:** catalog tables use `ON DELETE RESTRICT` (deactivate instead of delete). Vehicles and users are **soft-deleted**, because requests reference them. Child rows (provider_services, hours, compatibility, tokens) use `ON DELETE CASCADE` from their parent. On account deletion, personal fields are anonymised.
- **Integrity in the database, not just in Java:**
  - `CREATE UNIQUE INDEX ux_one_active_request ON assistance_requests(customer_user_id) WHERE status IN ('PENDING','ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS');`
  - `CREATE UNIQUE INDEX ux_one_open_offer ON assistance_request_attempts(request_id) WHERE status = 'OFFERED';`
  - `UNIQUE (request_id, provider_id)` and `UNIQUE (request_id, attempt_no)` on attempts.
  - `CHECK (rating BETWEEN 1 AND 5)`, `CHECK (manufacture_year BETWEEN 1950 AND 2100)`, and status `CHECK`s.
- **Indexes (initial):** `assistance_request_attempts(status, expires_at)` (scheduler sweep); `assistance_request_attempts(provider_id, status)` (provider's incoming offers); `assistance_requests(status, expires_at)` (expiry sweep); `GIST(providers.location)`; `providers(verification_status, accepting_requests)`; `provider_services(service_id)`; `provider_vehicle_compatibility(category_id, fuel_type_id)`; `assistance_requests(assigned_provider_id, status)`; `assistance_requests(customer_user_id, created_at DESC)`; `notifications(user_id, read_at)`; `request_status_history(request_id, created_at)`.
- **Designed but deferred:** `service_areas` (polygons), `review_reports`, `complaints`, `payments`, `provider_staff`.

Full table descriptions, SQL `CREATE TABLE` scripts, sample data and the OpenAPI spec are produced in **M1** (design docs) and become **Flyway migrations** in M2–M4.

### Example nearby search (preview of M5)

```sql
-- :lng, :lat = user location; :radius_m = search radius in metres
SELECT p.id, p.business_name, p.rating_avg, p.rating_count,
       ST_Distance(p.location, ST_MakePoint(:lng, :lat)::geography) AS distance_m
FROM providers p
JOIN provider_services ps ON ps.provider_id = p.id AND ps.service_id = :service_id
WHERE p.verification_status = 'APPROVED'
  AND ST_DWithin(p.location, ST_MakePoint(:lng, :lat)::geography,
                 LEAST(:radius_m, p.service_radius_km * 1000))
  AND EXISTS (SELECT 1 FROM provider_vehicle_compatibility c
              WHERE c.provider_id = p.id
                AND c.category_id = :category_id
                AND (c.fuel_type_id IS NULL OR c.fuel_type_id = :fuel_type_id))
ORDER BY distance_m
LIMIT 50;
```
Note that `ST_MakePoint` takes **longitude first**. This is the most common PostGIS bug.

---

## 6A. API design (v1 summary)

All mobile endpoints are under **`/api/v1`**, use JSON, and authenticate with `Authorization: Bearer <access token>`. The full OpenAPI specification (request/response schemas, validation, examples) is written in **M1** and then generated from code by springdoc-openapi. The admin dashboard is **not** part of this API: it lives at `/admin/**` with session login (Section 5).

### Conventions
- **IDs:** UUIDs. **Time:** ISO-8601 in UTC (`2026-12-08T11:50:00Z`). **Coordinates:** `{ "lat": 6.9344, "lng": 79.8500 }` in JSON (the backend converts to PostGIS longitude-first).
- **Paging:** `?page=0&size=20` → `{ "items": [...], "page": 0, "size": 20, "totalItems": 57 }`.
- **Idempotency:** `POST /assistance-requests` requires an `Idempotency-Key` header (a UUID generated by the app). A retry with the same key returns the original request instead of creating a duplicate.
- **Errors:** every error uses one shape (RFC 9457 Problem Details):

```json
{
  "type": "https://autorescue.app/problems/validation-error",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more fields are invalid.",
  "instance": "/api/v1/vehicles",
  "code": "VALIDATION_ERROR",
  "errors": [ { "field": "manufactureYear", "message": "must be between 1950 and 2027" } ],
  "traceId": "4f1c2a9e7b"
}
```

| Status | When |
|---|---|
| 400 | Validation failure, malformed JSON |
| 401 | Missing, invalid or expired access token |
| 403 | Authenticated but wrong role, or not the owner of the resource |
| 404 | Resource not found **or not visible to you** (avoids leaking existence) |
| 409 | State conflict: illegal status transition, offer already timed out, duplicate active request, email already registered |
| 422 | Business rule failure that isn't a conflict, e.g. a provider not eligible for this vehicle |
| 429 | Rate limit exceeded (login, register, request creation) |

### Endpoints

`A` = built in MVP-A, `B` = built in MVP-B. Role `Any` = any authenticated user.

| Method | Path | Role | Rel. | Purpose |
|---|---|---|---|---|
| POST | `/auth/register` | Public | A | Register as CUSTOMER or PROVIDER (ADMIN accounts are never self-registered). Requires `ageConfirmed: true` and the accepted `termsVersion` (SRS FR-AUTH-10) |
| POST | `/auth/login` | Public | A | Returns access token + refresh token |
| POST | `/auth/refresh` | Public (refresh token) | A | Rotates the refresh token, returns a new pair |
| POST | `/auth/logout` | Any | A | Revokes the refresh token |
| POST | `/auth/password-reset/request` | Public (rate-limited) | B | `{ "email" }`. Always answers `202`, whether or not the email exists (SRS FR-AUTH-08) |
| POST | `/auth/password-reset/confirm` | Public (single-use token) | B | `{ "token", "newPassword" }`. Token valid 30 minutes |
| GET / PUT | `/users/me` | Any | A | View or update own profile |
| DELETE | `/users/me` | Any | B | Account deletion (soft-delete + anonymise) |
| GET | `/vehicle-categories`, `/fuel-types`, `/services`, `/problem-types` | Public | A | Catalog lookups (problem-types in B) |
| GET | `/vehicle-brands`, `/vehicle-brands/{id}/models` | Public | A | Brand/model pickers |
| GET / POST | `/vehicles` | CUSTOMER | A | List / add own vehicles |
| GET / PUT / DELETE | `/vehicles/{id}` | CUSTOMER (owner) | A | Manage one vehicle (DELETE = soft delete) |
| POST | `/providers` | PROVIDER | A | Create own business profile (one per account) |
| GET / PUT | `/providers/me` | PROVIDER | A | View / update own profile, location and `serviceRadiusKm` |
| PUT | `/providers/me/services` | PROVIDER | A | Replace the offered service list |
| PUT | `/providers/me/vehicle-compatibility` | PROVIDER | A | Replace the supported category + powertrain list |
| PUT | `/providers/me/operating-hours` | PROVIDER | A | Replace the weekly hours |
| PATCH | `/providers/me/availability` | PROVIDER | A | `{ "acceptingRequests": true }` |
| GET / POST | `/providers/me/documents` | PROVIDER | A | List / upload verification documents (multipart, PDF/JPG/PNG, size-limited) |
| GET | `/providers/nearby` | **Public** (rate-limited; SRS Q2) | A | Search: `lat, lng`, `categoryId` + `fuelTypeId` (or `vehicleId` when logged in), `serviceId`, `radiusKm` (default 15, max 50), `sort=recommended\|distance`, `emergency=true\|false` |
| GET | `/providers/{id}` | Public | A | Provider profile including business phone (approved providers only) |
| GET | `/providers/{id}/services` | Public | A | Services of one provider |
| GET | `/providers/{id}/reviews` | Public | B | Paged visible reviews |
| POST | `/assistance-requests` | CUSTOMER | B | Create a request and offer it to `selectedProviderId` (body below) |
| GET | `/assistance-requests/my` | CUSTOMER | B | Own request history (paged) |
| GET | `/assistance-requests/{id}` | Owner customer, offered or assigned provider, ADMIN | B | Details. A provider with an **open offer** sees distance, area, vehicle and problem but **not** the exact location or phone number until they accept |
| GET | `/assistance-requests/{id}/timeline` | Owner customer, assigned provider, ADMIN | B | Status history + attempt summary (customers see attempt numbers and outcomes, not other providers' names) |
| POST | `/assistance-requests/{id}/accept` | PROVIDER holding the open offer | B | Accept the current attempt. `409` if it has timed out or been withdrawn |
| POST | `/assistance-requests/{id}/reject` | PROVIDER holding the open offer | B | `{ "reason": "..." }` (optional). Triggers automatic fallback |
| PATCH | `/assistance-requests/{id}/status` | Assigned PROVIDER | B | `{ "status": "ON_THE_WAY", "note": "..." }`. Only legal transitions are accepted |
| POST | `/assistance-requests/{id}/cancel` | Owner customer; assigned provider after acceptance | B | `{ "reason": "..." }` (reason required after acceptance) |
| GET | `/providers/me/offers` | PROVIDER | B | Currently open offers, with `expiresAt` for the countdown |
| GET | `/providers/me/jobs` | PROVIDER | B | Accepted and finished jobs (`?status=`) |
| POST | `/reviews` | CUSTOMER (owner of a COMPLETED request) | B | `{ "requestId", "rating": 1-5, "comment" }`, one per request |
| POST / DELETE | `/devices`, `/devices/{token}` | Any | B | Register / remove an FCM device token |
| GET | `/notifications` | Any | B | Paged in-app notifications |
| PATCH | `/notifications/{id}/read` | Any (owner) | B | Mark as read |

### Example: create an assistance request (MVP-B)

`POST /api/v1/assistance-requests`, header `Idempotency-Key: 9b2f…`

```json
{
  "vehicleId": "3f0e8c1a-…",
  "problemTypeId": 3,
  "serviceId": 5,
  "description": "Rear left tyre burst, car is on the hard shoulder.",
  "location": { "lat": 7.0873, "lng": 79.9990, "accuracyM": 15 },
  "locationNote": "Near the Kadawatha interchange",
  "selectedProviderId": "a71c…",
  "autoFallback": true
}
```

`201 Created`:

```json
{
  "id": "e5d2…",
  "status": "PENDING",
  "expiresAt": "2026-12-08T12:05:00Z",
  "currentAttempt": {
    "attemptNo": 1,
    "providerId": "a71c…",
    "providerName": "Kadawatha Tyre Centre",
    "status": "OFFERED",
    "expiresAt": "2026-12-08T11:52:00Z"
  },
  "maxAttempts": 5
}
```

Errors: `409 ACTIVE_REQUEST_EXISTS`, `422 PROVIDER_NOT_ELIGIBLE`, `422 PROVIDER_NOT_ACCEPTING`, `429 RATE_LIMITED`.

---

## 7. Development milestone plan

Rough estimates assume about 15–20 hours per week. They are planning guesses, not promises.

> **Approved planning estimate (R-1, 2026-12-09): 28–31 weeks for M2–M12** at about 17.5 h/week, full scope kept. The task-level estimate per milestone (hours, dependencies, priorities, "done when") is in `docs/07-dev-backlog.md` and replaces the "Est." column below, which is kept as the original guess.

| # | Milestone | Main output | Depends on | Est. |
|---|---|---|---|---|
| **M0** ✅ | Environment & repo | Tools installed, repo skeleton, PostgreSQL 17 + PostGIS 3.5 in Docker Compose, first commit on GitHub | — | 1 wk |
| **M1** ✅ | Design docs | **Completed 2026-12-09.** SRS, use cases, activity and sequence diagrams, architecture, database + validated schema, OpenAPI, state machines, screens + design system + logo + clickable mockups, emergency-journey test, development backlog | M0 | 2 wks |
| **M2** | Backend foundation | Spring Boot project (**Java 21, Maven Wrapper**), Flyway V1, `ProblemDetail` error handling, springdoc Swagger UI, health check, Testcontainers with PostGIS, GitHub Actions CI | M1 | 1 wk |
| **M3** | Auth & users | Register, login, refresh (rotating, hashed), logout, `/users/me`, **two security filter chains** (API JWT + admin session), role-based access (CUSTOMER/PROVIDER/ADMIN), rate limiting | M2 | 1.5 wks |
| **M4** | Catalog & vehicles | Seeded categories, fuel types, brands, models, services, problems; vehicle CRUD | M3 | 1 wk |
| **M5** | Providers | Provider profile, services, compatibility, hours, availability, document upload | M4 | 2 wks |
| **M6** | Discovery API | PostGIS nearby search, filters, ranking, provider details | M5 | 1.5 wks |
| **M7** | Admin web (MVP-A) | Thymeleaf login, provider verification, suspend user/provider, audit log | M5 | 1 wk |
| **M8** | Flutter app — MVP-A | **Mobile toolchain setup first** (Flutter SDK, Android Studio, SDK, emulator, `flutter doctor`), then theme and widgets, auth, vehicles, discovery list and map, provider details, provider screens | M3–M6 (can start UI shells after M1) | 4 wks |
| ✅ | **MVP-A internal demo** | Working discovery app on your phone | M6–M8 | — |
| **M9** | Assistance requests | Request + attempt state machines, `assistance_request_attempts`, scheduler (attempt timeout 2 min, auto-fallback, request expiry), accept/reject race tests, timeline API, Flutter flows for both roles (offer countdown, "contacting provider 2 of 5") | MVP-A | 3–4 wks |
| **M10** | Notifications & reviews | FCM, device tokens, notifications inbox, polling, reviews and rating aggregates | M9 | 1.5 wks |
| **M11** | Hardening & deployment | Account deletion, privacy policy, security review, backups, VPS + HTTPS, monitoring, signed AAB | M10 | 2 wks |
| **M12** | Testing & Play Store | Real-world test with onboarded providers, closed testing track, store listing, Data safety form, production release | M11 | 2–4 wks (includes Google's testing period) |

**Critical path:** M0 → M1 → M2 → M3 → M4 → M5 → M6 → M8 → M9 → M10 → M11 → M12. M7 can be built alongside M8.
**In parallel, from M1 onward:** start talking to real garages. Provider onboarding is the slowest part of the business.

---

## 8. Repository and folder structure

One **monorepo**: one place for issues, docs and CI, and easy for a solo developer.

```
autorescue/                         ← repo root, path WITHOUT spaces, e.g. D:\dev\autorescue
├── README.md
├── BACKLOG.md                      ← deferred ideas live here, not in the MVP
├── .gitignore
├── .editorconfig
├── .github/
│   └── workflows/
│       ├── backend-ci.yml          ← build + test (Testcontainers)
│       └── mobile-ci.yml           ← flutter analyze + test
├── docs/
│   ├── 00-project-plan.md          ← this file
│   ├── 01-srs.md
│   ├── uml/                        ← use-case, activity and sequence diagrams (M1)
│   ├── 02-architecture.md
│   ├── 03-database.md
│   ├── 04-request-state-machine.md
│   ├── 05-api/openapi.yaml
│   ├── 06-ui/ (wireframes, design tokens)
│   ├── adr/                        ← short "Architecture Decision Records"
│   └── legal/ (privacy-policy.md, terms.md)
├── infra/
│   ├── docker-compose.dev.yml      ← PostGIS (+ pgAdmin) for local development
│   ├── docker-compose.prod.yml     ← later (M11)
│   └── .env.example                ← variable NAMES only, never real secrets
├── backend/
│   ├── pom.xml                    ← Maven, Java 21
│   ├── mvnw, mvnw.cmd, .mvn/      ← Maven Wrapper (no global Maven install needed)
│   └── src/
│       ├── main/java/com/autorescue/
│       │   ├── AutoRescueApplication.java
│       │   ├── common/        (config, security, error, util)
│       │   ├── auth/          (api, application, domain, infra)
│       │   ├── user/
│       │   ├── catalog/       (vehicle categories, fuel types, brands, models, services, problems)
│       │   ├── vehicle/
│       │   ├── provider/
│       │   ├── discovery/
│       │   ├── assistance/
│       │   ├── review/
│       │   ├── notification/
│       │   ├── storage/
│       │   └── admin/         (web = Thymeleaf controllers, application = admin services, api = future REST for React)
│       ├── main/resources/
│       │   ├── application.yml
│       │   ├── application-dev.yml
│       │   ├── db/migration/  (V1__init.sql, V2__seed_catalog.sql, …)
│       │   └── templates/admin/
│       └── test/java/com/autorescue/...
└── mobile/
    ├── pubspec.yaml
    ├── l10n.yaml                    ← localization from day one
    ├── android/
    └── lib/
        ├── main.dart
        ├── app/            (router, theme, env config)
        ├── core/           (api client, auth storage, errors, widgets, l10n)
        └── features/
            ├── auth/       (data, domain, presentation)
            ├── profile/
            ├── vehicles/
            ├── discovery/
            ├── assistance/
            ├── notifications/
            ├── reviews/
            └── provider/   (dashboard, profile, services, requests, jobs)
```

**Build tool (D7, confirmed):** **Maven** with the Maven Wrapper. Always run `.\mvnw.cmd …` on Windows (or `./mvnw` in Git Bash), so everyone and CI use the same Maven version.

**Git workflow:** `main` is always working. Use short-lived `feature/<name>` branches, conventional commits (`feat:`, `fix:`, `docs:`), and one PR per task, even when you're the only reviewer.

---

## 9. Tools and software to install (Windows)

| Tool | Purpose | Notes |
|---|---|---|
| **Enable CPU virtualization (BIOS/UEFI)** | Required for Docker and the Android emulator | Intel VT-x / AMD SVM. Check in Task Manager → Performance → CPU → "Virtualization: Enabled" |
| **Git for Windows** | Version control | Set `git config --global core.autocrlf true` |
| **GitHub account** | Remote repo, CI | Private repo to start |
| **JDK 21 (Eclipse Temurin)** | Run and build Spring Boot | During install, tick "Set JAVA_HOME" and "Add to PATH". Maven itself comes via the wrapper in M2 |
| **IntelliJ IDEA** (Community is enough) | Backend IDE | Ultimate adds Spring and database tools, but isn't required |
| **Docker Desktop** (WSL 2 backend) | Runs PostgreSQL + PostGIS locally | Replaces a native Postgres install |
| **pgAdmin 4** or **DBeaver** | Database GUI | DBeaver shows PostGIS geometries on a map |
| **Flutter SDK (stable)** | Mobile development | Extract to e.g. `D:\dev\flutter` (**no spaces**), add `bin` to PATH, run `flutter doctor` |
| **Android Studio** | Android SDK, emulator, Flutter plugin | Install the Android SDK command-line tools, then run `flutter doctor --android-licenses` |
| **VS Code** (optional) | Lightweight Flutter editing | Flutter + Dart extensions |
| **Postman** (or Bruno) | API testing | Bruno stores collections as files in Git |
| **Figma** | Wireframes and design system | Free plan is enough |
| A real **Android phone** | Location and real-world testing | Enable Developer options → USB debugging |

Later (not yet): a Firebase project (M10), a Google Cloud project with a Maps API key (M8), a Play Console account (M12; one-time registration fee).

---

## 10. Current task: M0 — Environment & repository setup

The step-by-step instructions live in the repository's **`README.md` → "M0: Local setup"**. In short:

1. Enable CPU virtualization in BIOS/UEFI and install the tools from Section 9.
2. Put the repository at `D:\dev\autorescue` (a path without spaces), initialise Git, and push to a private GitHub repo.
3. Copy `infra/.env.example` to `infra/.env` and set local passwords.
4. `docker compose -f docker-compose.dev.yml up -d` in `infra/`, then verify PostGIS and run the Colombo→Kandy distance check.

**Result (2026-12-08): ✅ complete.** Only the GitHub push is outstanding. Verified: Java 21.0.13 with permanent `JAVA_HOME`; Git 2.56.1; Docker Desktop 4.102.0; `autorescue-db` healthy; `postgis 3.5.2` and `citext 1.6`; Colombo→Kandy = 95.2 km; port 5432 reachable from Windows; a test row survived `down`/`up`; first local commit `7a913f8` with `infra/.env` ignored.

**Original done-criteria:** `docker run --rm hello-world` works, the `db` container is `healthy`, `SELECT postgis_full_version();` returns a version, the distance check returns 95.2 km, and the first commit is on GitHub.

**Next:** M1, the design docs (SRS, use cases, activity and sequence diagrams, architecture, database, OpenAPI, state machines, screen designs, task backlog).

## 10b. M1 — Software design & documentation: ✅ COMPLETED 2026-12-09

| Step | Deliverable | File | Status |
|---|---|---|---|
| 1 | Software Requirements Specification | `docs/01-srs.md` | ✅ v1.0.5 approved (R-4) |
| 2 | Use-case model | `docs/uml/use-cases.md` | ✅ v1.0 approved |
| 3 | Activity diagrams | `docs/uml/activity-diagrams.md` | ✅ v1.0 approved |
| 4 | Sequence diagrams (incl. outbox SD-09) | `docs/uml/sequence-diagrams.md` | ✅ v1.1 approved |
| 5 | System architecture (16 ADRs) | `docs/02-architecture.md` | ✅ v1.3 approved 2026-12-09 |
| 6 | Database design + validated schema draft (47 tests) | `docs/03-database.md`, `docs/03-database-schema-draft.sql` | ✅ v1.1 approved 2026-12-09 |
| 7 | API specification (OpenAPI): 43 paths, 50 operations, 31 error codes incl. the 8 approved | `docs/05-api/openapi.yaml`, `docs/05-api/README.md` | ✅ v1.1 approved 2026-12-09 |
| 8 | Request and attempt state machines (model-checked, race-tested) | `docs/04-request-state-machine.md` | ✅ v1.0 approved 2026-12-09 |
| 9 | Screens, design system, logo, clickable mockups, emergency-journey test | `docs/06-ui/` | ✅ v1.0.1 approved (R-2, R-3: final visual/branding review in M8) |
| 10 | Development task backlog (M2–M12) | `docs/07-dev-backlog.md` | ✅ v1.1 approved (R-1, R-4) |

> Where Sections 5–6 of this plan differ in detail from `docs/02-architecture.md` or `docs/03-database.md`, **those documents win**: they are the approved, more recent design.

---

## 10c. M2 — Backend foundation: 🔄 IN PROGRESS

| Task | What | Status |
|---|---|---|
| M2-BE-01 | Spring Boot 4.2.0 project, Maven Wrapper, 11 feature modules + `common`, `ModuleStructureTest` | ✅ 2026-12-09 |
| M2-BE-02 | ArchUnit 1.5.1 module and layer rules (`ArchitectureRules`), self-tests with planted violations | ✅ 2026-12-09 |
| M2-BE-03 | RFC 9457 error format (`ProblemDetail` + `code`), 31 codes, validation errors, no-leak 500 | ✅ 2026-12-09 |
| M2-DB-01 | Flyway V1 (structure) + V2 (LK emergency numbers), tested against the approved draft with Testcontainers | ✅ 2026-12-09 |
| M2-DB-02 | All M1 database tests automated (JUnit + Testcontainers), incl. V3 fix; 142/142 green | ✅ 2026-12-10 |
| M2-BE-04 | springdoc OpenAPI + contract test against `openapi.yaml`; Swagger UI dev-only; 164/164 green | ✅ 2026-12-10 |
| M2-BE-05 | Profiles dev/test/prod, `.env` loading, `/actuator/health` with database check, prod refuses to start without `DB_*`, gitleaks clean; local database migrated (V1–V3); 185/185 green | ✅ 2026-12-10 |
| M2-BE-06 | Transactional outbox + 5 s dispatcher skeleton (`SKIP LOCKED`, retries, expiry, no channels yet); 222/222 green | ✅ 2026-12-10 |
| M2-OPS-01 … M2-DOC-01 | See `docs/07-dev-backlog.md` | ⏳ |

## M1 sign-off decisions (2026-12-09)

| # | Decision | Final detail |
|---|---|---|
| R-1 | Schedule | Full scope kept; planning estimate 28–31 weeks at ~17.5 h/week. Security, emergency-flow, offline and performance testing are never cut to save time |
| R-2 | Design system and mockups | Approved, subject to a final visual review; screens must stay consistent with the SRS and the emergency-journey requirements |
| R-3 | Logo | AutoRescue name and logo direction approved, subject to a final branding review; must work at small Android icon sizes and on light and dark backgrounds |
| R-4 | SRS and backlog | SRS 1.0.5 and the 79-task backlog approved, subject to a final consistency check (done: `docs/09-m1-signoff.md` §2) |
| R-5 | Start of M2 | Only after the owner reviews the sign-off report and confirms the GitHub push; then one small task at a time, explained step by step |

## Confirmed decisions (2026-12-08)

| # | Decision | Final detail |
|---|---|---|
| D1 | Request routing | One provider at a time. Attempt timeout **2 min (configurable)**. On rejection or timeout, automatically offer to the next eligible provider. Every attempt and its outcome is stored. No simultaneous offers in the MVP |
| D2 | Admin dashboard | Thymeleaf, server-rendered, inside Spring Boot at `/admin/**`. Logic in admin services so React can be added later |
| D3 | Local database | PostgreSQL 17 + PostGIS 3.5 in Docker Compose |
| D4 | Accounts | Exactly one role per account: CUSTOMER, PROVIDER or ADMIN. Spring Security role-based access control |
| D5 | Service area | Configurable radius (`service_radius_km`) around the provider's registered location, searched with PostGIS |
| D6 | MVP split | MVP-A (discovery) is built and tested before MVP-B (assistance) |
| D7 | Backend build | Java 21 + Spring Boot + **Maven** (wrapper) |
| D8 | Request status | `EXPIRED` = overall request expiry passed without acceptance. A single provider not responding = attempt `TIMED_OUT`. Full request and attempt history is kept |
| D9 | Mobile toolchain timing | Flutter SDK, Android Studio, Android SDK and emulator are installed at the start of M8, not in M0, because M1–M7 don't need them (added 2026-12-08) |
| D10 | Spring Boot version | **Spring Boot 4.2.0** (latest stable, released 2026-11-19), not 3.x: Spring Boot 3.5 free support ended 2026-06-30, and the 4.2 line is expected to be supported past launch. Patch upgrades (4.2.x) are applied as they come; never a SNAPSHOT/milestone version (added 2026-12-09) |
