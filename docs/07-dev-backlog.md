# AutoRescue — Development Backlog M2–M12 (M1 step 10)

| | |
|---|---|
| **Document** | `docs/07-dev-backlog.md` |
| **Version** | 1.7 (1.1 approved at M1 sign-off; 1.2 D10 + M2-BE-01; 1.3 M2-BE-02; 1.4 M2-BE-03; 1.5 M2-DB-01; 1.6 M2-DB-02 batch A; 1.7 M2-DB-02 complete; 1.8 M2-BE-04; 1.9 M2-BE-05; 1.10 M2-BE-06) |
| **Date** | 2026-12-09 |
| **Built from** | Plan v0.9 §7 · SRS v1.0.5 · architecture v1.4 · database v1.2 · API v1.2 · state machines v1.0 · UI v1.0 · emergency-journey test v1.0 |

> **Priority.** **P1** = must be done before the release it belongs to (MVP-A or MVP-B), including every security, emergency-flow, offline and performance test. **P2** = useful, and could move to after launch only with your approval. Only one task is P2 today: M10-ADM-01.
> **Order.** Milestones follow the critical path below. Inside a milestone, tasks are listed in working order; a task starts only when everything in its "Depends on" column is done.

> **How to read it.** Each task has an ID `M<milestone>-<area>-<nn>`, what it depends on, an estimate in hours, the requirements or decisions it implements, and **"Done when"**: the check that proves it is finished. Estimates are planning guesses at about 15–20 h per week (17.5 h used for the week figures). Nothing here starts until you approve M1. Tasks marked **needs your approval** involve installs, costs or publishing.

Areas: BE backend · DB database · AU auth · CAT catalogue · VEH vehicles · PRV providers · DSC discovery · ADM admin web · UI/APP Flutter · OFF offline · REQ requests · NOT notifications · REV reviews · SEC security · OPS operations · TST tests · DOC docs · DATA/BRD/STR launch data, brand, store · ENV tooling · PRF performance · REL release.

## Progress

| Task | Status | Evidence |
|---|---|---|
| M2-BE-01 | ✅ Done 2026-12-09 | `mvnw verify` BUILD SUCCESS on the owner's PC: 4 tests, 0 failures (`AutoRescueApplicationTests` 1, `ModuleStructureTest` 3); `target/autorescue-backend-0.0.1-SNAPSHOT.jar` built with Spring Boot 4.2.0 |
| M2-BE-02 | ✅ Done 2026-12-09 | ArchUnit 1.5.1 (test scope only). Owner's PC: `mvnw verify` BUILD SUCCESS, **15 tests, 0 failures, 0 errors, 0 skipped**: `ArchitectureTest` 4 (real code), `ArchitectureRulesSelfTest` 7 (clean example passes; all 6 planted violations caught). Review then added 2 guard checks against an empty import (16 tests; re-run before commit). Not in the JAR |
| M2-BE-03 | ✅ Done 2026-12-09 | Owner's PC: `mvnw verify` BUILD SUCCESS, **67 tests, 0 failures, 0 errors, 0 skipped**: `ErrorCodeTest` 35 (the 31 codes equal `openapi.yaml` in order; one check per code for status, title and type; 409/422 rule), `ApiExceptionHandlerTest` 16 (approved problem shape, extras, Retry-After, validation incl. Spring 7.1 method validation, malformed, 404, no-leak 500), plus the 16 earlier tests. Added `spring-boot-starter-validation` (approved). First build failed on a method that does not exist in Spring 7.1.0; fixed after checking the real 7.1.0 API |
| M2-DB-01 | ✅ Done 2026-12-09 | Owner's PC: `mvnw verify` BUILD SUCCESS, **76 tests, 0 failures, 0 errors, 0 skipped** (67 earlier + 9 new): `FlywayMigrationTest` 6 (V1 and V2 applied; 26 tables; GiST index; exactly LK 119, 1990, 110; no support contacts; temporary database only), `SchemaMatchesApprovedDraftTest` 3 (starts empty; Flyway database equals the draft, **0 differences**; planted difference detected). Temporary `postgis/postgis:17-3.5` containers only; local `autorescue-db` checked unchanged before and after. Migration plan: database v1.3 §10 |
| M2-DB-02 | ✅ Done 2026-12-10 (CI run confirmed in M2-OPS-01) | Owner's PC, `mvnw verify` with the project's Maven Wrapper (also run from IntelliJ and VS Code): BUILD SUCCESS, **142 tests, 0 failures, 0 errors, 0 skipped** (76 before M2-DB-02 + 66 new). All M1 database tests 1–47 and the 9 UI-7 checks automated in `db/rules/` (batch A: 1–14, 16, 19, UI-7; batch B: 15, 17–37, spatial index; batch C: 38–47), plus DB-12a, DB-45a, a schema-wide CHECK-length guard and self-checks of the test machinery. Isolated database copy per test (temporary `postgis/postgis:17-3.5`), exact constraint/trigger checks, real two-session races verified via `pg_stat_activity`. **Defect found and fixed:** `doc_type varchar(20)` too short for `BUSINESS_REGISTRATION` → Flyway **V3** (owner-approved; V1/V2 unchanged; schema still equals the draft, 0 differences). Local `autorescue-db` never used. Details: database v1.5 §9 |
| M2-BE-04 | ✅ Done 2026-12-10 (CI run confirmed in M2-OPS-01) | Owner's PC, `mvnw verify` (Maven Wrapper, run from IntelliJ): BUILD SUCCESS, **164 tests, 0 failures, 0 errors, 0 skipped** (142 + 22 new). springdoc-openapi **3.2.1** (the line built on Spring Boot 4.2.0; swagger-core 3, Jackson 3). Decisions D1–D3 (owner, 2026-12-10): **D1** contract test = every implemented endpoint must match `openapi.yaml` (method, path, parameters incl. path-level `$ref`, response codes, request body present and required/optional, login vs public); not-yet-built operations allowed and counted (52 today); a fake controller proves 7 kinds of mismatch are caught (wrong path, wrong HTTP method, extra parameter, missing response code, optional vs required body, public vs login, outside `/api/v1`); the test fails if `/v3/api-docs` does not answer 200 with a document; schema comparison added with the first DTOs (M3/M4). **D2** Swagger UI offers the approved contract (`/api-contract/openapi.yaml`, packaged unchanged from `docs/05-api/`) and the generated document (`/v3/api-docs`). **D3** documentation off by default (incl. prod); new `application-dev.yml` only switches it on; the stock Swagger UI files (`/webjars/swagger-ui/**`) also answer 404 unless it is on (found in final review). No endpoint, schema, error code or migration changed |
| M2-BE-05 | ✅ Done 2026-12-10 (CI run confirmed in M2-OPS-01) | Owner's PC, `mvnw verify` (run from IntelliJ): BUILD SUCCESS, **185 tests, 0 failures, 0 errors, 0 skipped** (164 + 21 new). Spring Boot Actuator: only `/actuator/health` exists and is public; it answers `UP` only when the database check passes, `DOWN` with HTTP 503 otherwise (`HealthCheckTest`, `HealthDatabaseCheckTest`, `HealthWhenDatabaseIsDownTest`); every other Actuator address answers 404; Spring Boot 4's Kubernetes probe addresses switched off. Profiles: shared `application.yml` (safe for production, no database settings, Flyway `clean` forbidden); **dev** = `application-dev.yml` reads the git-ignored `infra/.env` (`DB_*` fall back to the container's `POSTGRES_*`), shows health details, keeps the M2-BE-04 documentation switches and binds the development server to `127.0.0.1` only (`server.address`; reachable from this PC, not from other devices; checked by the automated configuration test `ConfigurationFilesTest`, which also proves the shared and prod files set no address; a live check of the binding on a running server has not been done: the first local run below was before this setting and listened on all addresses); **test** = Testcontainers set up in code, never `.env` or the local database; **prod** = `application-prod.yml`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` from the environment only, and `ProductionSettingsCheck` refuses to start without them (names reported, never values; JWT, FCM and mail secrets are added by their own tasks). `ConfigurationFilesTest` proves no `application*.yml` holds a secret value. **gitleaks** (official Docker image, project mounted read-only, values redacted): 19 commits + all working folders, **no leaks found** (`infra/.env` not scanned; it is git-ignored). IntelliJ run configuration **Backend - Run app (dev, local database)** added. **First local run (2026-12-10, owner-approved):** read-only inspection first (only PostGIS objects, no Flyway history), backup `D:\dev\autorescue-backups\autorescue-before-first-migration-20261210-031442.dump` (verified with `pg_restore --list`), then **Backend - Run app (dev, local database)**: Flyway applied V1, V2, V3 successfully (now at v3), 26 tables + 1 view, 6 functions, 8 triggers, 3 LK emergency numbers; `/actuator/health` HTTP 200 `UP` with `db` UP (PostgreSQL); graceful shutdown, no connections left. **Backup restore test (2026-12-10, owner-approved):** restored into an empty database in a separate temporary `postgis/postgis:17-3.5` container (own volume, no published port): `pg_restore` without errors, the same 6 extensions (PostGIS 3.5.2), `spatial_ref_sys` 8,500 rows (recreated by `CREATE EXTENSION postgis`; the archive holds 0 rows of it by PostGIS design), same tables per schema; temporary container and volume then removed; `autorescue-db` and the backup file verified unchanged before and after |
| M2-BE-06 | ✅ Done 2026-12-10 (CI run confirmed in M2-OPS-01) | Owner's PC, `mvnw verify` (Maven Wrapper, run from IntelliJ): BUILD SUCCESS, **222 tests, 0 failures, 0 errors, 0 skipped** (185 + 37 new). Transactional outbox (ADR-07, SD-09) in `notification` on the existing `outbox_messages` table (Flyway V1; **no new migration**), plain parameterised SQL through `JdbcClient` (decision D1; no JPA). **Same transaction:** `OutboxService.enqueue()` requires the caller's transaction (`MANDATORY`); commit saves message and change together, rollback or a later failure saves neither, no transaction is refused (`OutboxEnqueueTest`). Payload: deep read-only JSON snapshot taken at creation (later changes by the caller cannot alter it; non-JSON values refused). **Dispatcher skeleton:** every 5 s (`autorescue.outbox.interval`), batch 50, one transaction per run, `FOR UPDATE SKIP LOCKED` (two dispatchers never take the same message, tested); senders are a `notification.domain.OutboxSender` per channel, **none yet** (no channels until M10): messages of a channel without a sender are never read or changed and cannot fill the batch (D3). **Retries (D2):** attempt 1 is the first try; after failed attempts 1–7 wait 30 s, 2 min, 10 min, 30 min, 1 h, 2 h, 4 h; attempt 8 is the last, then `FAILED` (`autorescue.outbox.max-attempts` = 8; every delay tested). **Expiry (D4):** `expires_at` passed → `EXPIRED`, never sent; checked again just before each send (F1). Sender `Exception`, `LinkageError` or `AssertionError` = failed attempt; serious JVM errors undo the run, nothing lost (F2). Shared UTC `Clock` (`common.time.ClockConfig`) makes all time tests exact; background job on by default, off in tests that call the dispatcher directly (D5). **Logs:** ids, types and counts only, never payloads or error texts (automated log-capture test, F3). ArchUnit green (`notification` uses no other module). No REST endpoint, no `openapi.yaml`, configuration file or migration change |

## Definition of Done (every task)

1. Code follows the module rules (ArchUnit green) and the approved docs; any deviation is written down first.
2. Tests written and passing in CI (unit, plus Testcontainers + PostGIS where the database is involved).
3. API changes match `openapi.yaml` (contract test) and error codes come from the approved list.
4. No secret in git (gitleaks), no new warning in lint.
5. User-facing text in localisation files; screens match the mockups and the design system in light **and** dark.
6. Docs updated (README, plan, this backlog's status column) and committed with a clear message.


## Summary

| Milestone | Title | Tasks | Hours | Weeks @17.5 h | Plan estimate |
|---|---|---|---|---|---|
| M2 | Backend foundation | 10 | 49 | 2.8 | 1 wk |
| M3 | Auth and users | 9 | 50 | 2.9 | 1.5 wks |
| M4 | Catalogue and vehicles | 4 | 21 | 1.2 | 1 wk |
| M5 | Providers | 7 | 40 | 2.3 | 2 wks |
| M6 | Discovery API | 4 | 25 | 1.4 | 1.5 wks |
| M7 | Admin website (MVP-A) | 5 | 33 | 1.9 | 1 wk |
| M8 | Flutter app — MVP-A | 14 | 113 | 6.5 | 4 wks |
| M9 | Assistance requests (MVP-B core) | 10 | 112 | 6.4 | 3–4 wks |
| M10 | Notifications and reviews | 4 | 30 | 1.7 | 1.5 wks |
| M11 | Hardening and deployment | 5 | 36 | 2.1 | 2 wks |
| M12 | Testing and Play Store | 7 | 39 | 2.2 | 2–4 wks |
| **Total** | | **79** | **548** | **31.3** | 21–26 wks |

**Approved schedule (R-1, 2026-12-09):** keep the full scope. The planning estimate is **28–31 weeks** at about 17.5 hours per week (548 task hours; M7 overlaps M8, which saves about 2 weeks on the calendar). Security, emergency-flow, offline and performance testing are **not** to be removed to shorten the schedule.

Google's closed-testing period in M12 adds calendar time that isn't work time.

**Critical path:** M2 → M3 → M4 → M5 → M6 → M8 → M9 → M10 → M11 → M12. M7 runs alongside M8. Flutter UI shells (M8-UI-01, M8-UI-02) can start right after M1 approval because the design system is ready.

**Tests carried forward from M1:** database tests (47 + UI-7) → M2-DB-02 · state-machine tests SM-T01…T40 → M9 · emergency-journey scenarios ET-01…ET-22 → M8-TST-03 and M12-TST-02.

## M2 — Backend foundation

**Goal:** A Spring Boot service that builds, tests and runs against PostGIS in CI, with the full database schema in place. **Starts after:** M1 approved. **Estimate:** 49 h ≈ 2.8 weeks (plan: 1 wk).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M2-BE-01 | P1 | ✅ **Done 2026-12-09.** Create Spring Boot **4.2** project (Java 21, Maven Wrapper; D10), package-by-feature skeleton for the **11 feature modules + `common`** | — | 4 | ADR-01, arch §4 | `./mvnw verify` green; module folders match arch §4 (`ModuleStructureTest`) |
| M2-BE-02 | P1 | ✅ **Done 2026-12-09.** ArchUnit rules: module boundaries (§4.1 rules 1–4 and the diagram's arrows), no cycles, layer direction as in arch §4.2 (api/web → application → domain; infra used only by application; infra uses domain), no Spring web code in domain | M2-BE-01 | 4 | arch §4.1, §4.2 | ArchUnit test fails on a planted violation, passes on clean code (`ArchitectureRulesSelfTest`) |
| M2-DB-01 | P1 | ✅ **Done 2026-12-09.** Flyway V1 from `03-database-schema-draft.sql` v1.2 (26 tables, triggers, views, seeds incl. LK emergency numbers) | M2-BE-01 | 6 | DB v1.2 | Migration runs on empty PostGIS 17-3.5; schema diff vs draft = 0 |
| M2-DB-02 | P1 | ✅ **Done 2026-12-10** (passing locally; CI run confirmed in M2-OPS-01). Port the 47 + UI-7 database tests to JUnit + Testcontainers (postgis/postgis:17-3.5) | M2-DB-01 | 10 | DB §9, SM §9.2 | All DB tests pass in CI; capacity, retention, anonymisation and emergency-not-empty triggers covered |
| M2-BE-03 | P1 | ✅ **Done 2026-12-09.** RFC 9457 `ProblemDetail` handler with `code`; the 31 error codes as an enum + mapping table (`common.error`: `ErrorCode`, `ApiException`, `ApiExceptionHandler`) | M2-BE-01 | 4 | API §5 | Unit test per code; unknown exceptions → 500 without stack trace |
| M2-BE-04 | P1 | ✅ **Done 2026-12-10** (passing locally; CI run confirmed in M2-OPS-01). springdoc OpenAPI: serve the contract; contract test that the running API matches `openapi.yaml` v1.2 | M2-BE-01 | 5 | API-1…7 | Diff test in CI; Swagger UI only in dev profile |
| M2-BE-05 | P1 | Config: profiles (dev/test/prod), `.env` loading, secrets never in git; health `/actuator/health` | M2-BE-01 | 3 | NFR-SEC-08 (was mislabelled NFR-SEC-05, which is rate limits; corrected 2026-12-10) | Health returns UP with DB check; no secret in repo (gitleaks scan); extends the `application-dev.yml` created in M2-BE-04 (keep its API-documentation switches) |
| M2-BE-06 | P1 | ✅ **Done 2026-12-10** (passing locally; CI run confirmed in M2-OPS-01). Transactional outbox table + 5 s dispatcher skeleton (no channels yet) | M2-DB-01 | 6 | ADR outbox, SD-09 | Message written in same tx; dispatcher retries; test with rollback writes nothing |
| M2-OPS-01 | P1 | GitHub Actions CI: build, unit + Testcontainers tests, ArchUnit, OpenAPI lint (redocly), gitleaks | M2-DB-02 | 5 | NFR-MAINT-01 | CI green on main, **including the M2-DB-02 database tests (Testcontainers) and the M2-BE-04 contract test running in CI**; badge in README |
| M2-DOC-01 | P1 | README: how to run backend locally (Docker Compose + mvnw); update plan and BACKLOG | M2-OPS-01 | 2 | — | A fresh clone runs in ≤ 10 commands |

## M3 — Auth and users

**Goal:** Secure registration, login, token rotation and the two security chains. **Starts after:** M2. **Estimate:** 50 h ≈ 2.9 weeks (plan: 1.5 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M3-AU-01 | P1 | Users domain + registration (role, name, email, phone, password, 18+ and terms flags) | M2 | 6 | FR-AUTH-01…03, 10 | Validation errors per field; duplicate email → 409; password hashed (BCrypt/Argon2) |
| M3-AU-02 | P1 | Login + JWT access token (15 min, HS256, `tv` claim) + refresh token rotation with family id and reuse detection | M3-AU-01 | 10 | FR-AUTH-04…06, ADR auth, SD-01/02 | Reuse of an old refresh token revokes the family and bumps token_version (test) |
| M3-AU-03 | P1 | Two security filter chains: `/api/v1/**` stateless JWT; `/admin/**` session + CSRF, 30 min idle / 8 h absolute | M3-AU-02 | 8 | arch §5.9 | Chain tests: JWT rejected on /admin, session rejected on /api; CSRF required; in the dev profile the API documentation (`/v3/api-docs/**`, `/swagger-ui/**`, `/api-contract/**`) stays reachable, and `ApiDocumentationOffByDefaultTest` still passes; `/actuator/health` stays public without login (M2-BE-05, arch §5.1) and `HealthCheckTest` still passes |
| M3-AU-04 | P1 | Token-version check: 30 s cache for API, every request for admin; logout; `SESSION_REVOKED`, `TOKEN_EXPIRED`, `ACCOUNT_DISABLED` | M3-AU-03 | 5 | FR-AUTH-07, approved codes | Disabled user blocked within 30 s on API and immediately on admin |
| M3-AU-05 | P1 | Rate limiting: Bucket4j behind `RateLimiter` interface, Caffeine-bounded (1 h idle eviction) for login, register, reset, public search | M3-AU-02 | 5 | NFR-SEC-03 | Limits return 429 `RATE_LIMITED` with Retry-After; memory bounded test |
| M3-AU-06 | P1 | `/users/me` get/update, change password (bumps token_version), theme preference field | M3-AU-04 | 4 | FR-USER-01…02, FR-USER-05 | Other sessions revoked after password change |
| M3-AU-07 | P1 | Password reset (MVP-B flag off until then): token, email port with log adapter | M3-AU-02 | 5 | FR-AUTH-08, `RESET_TOKEN_INVALID` | Token single-use, 30 min expiry, no user enumeration |
| M3-AU-08 | P1 | Seed first admin from env on startup (no default password) | M3-AU-01 | 2 | NFR-SEC-05 | Fails to start in prod without admin env vars |
| M3-TST-01 | P1 | Security tests: OWASP auth checklist (enumeration, brute force, JWT alg none, expired, tampered) | M3-AU-05 | 5 | NFR-SEC-01…04 | All pass in CI |

## M4 — Catalogue and vehicles

**Goal:** Reference data and customer vehicles. **Starts after:** M3. **Estimate:** 21 h ≈ 1.2 weeks (plan: 1 wk).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M4-CAT-01 | P1 | Catalogue read APIs: categories, fuel types, brands, models, services, problem types (+ problem→service) | M3 | 5 | FR-CAT-* | ETag/304 on catalogue; seeds from Flyway |
| M4-CAT-02 | P1 | Emergency and support contacts: public GET with ETag, admin service with audit and validation | M3, M2-DB-01 | 6 | FR-ADMIN-10, UI-7, API v1.2 | Never returns empty for LK; invalid number refused; audit row per change; support list may be empty |
| M4-VEH-01 | P1 | Vehicle CRUD for customers (category, fuel, brand/model or Other, year) | M4-CAT-01 | 6 | FR-VEH-01…04 | Only owner can see/edit; delete blocked when used by an active request |
| M4-TST-01 | P1 | API tests for catalogue, contacts and vehicles vs OpenAPI | M4-VEH-01 | 4 | API-1 | Contract tests green |

## M5 — Providers

**Goal:** Provider onboarding, verification data and availability. **Starts after:** M4. **Estimate:** 40 h ≈ 2.3 weeks (plan: 2 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M5-PRV-01 | P1 | Provider profile create/update: type, phone, address, location (geography), service radius, roadside flag, capacity | M4 | 8 | FR-PROV-01, DB-A | `PROVIDER_PROFILE_EXISTS`; location inside Sri Lanka bounds |
| M5-PRV-02 | P1 | Services and vehicle compatibility (category × fuel, 'all fuels') | M5-PRV-01 | 6 | FR-PROV-02, 03 | Replace-all semantics; validation |
| M5-PRV-03 | P1 | Opening hours incl. overnight and 24 h; 'open now' in Asia/Colombo | M5-PRV-01 | 6 | FR-PROV-04, DB-B | Overnight edge tests (23:00–02:00) |
| M5-PRV-04 | P1 | Document upload (PDF/JPG/PNG ≤ 5 MB) to local storage port; virus-safe content-type checks | M5-PRV-01 | 8 | FR-PROV-06 | Magic-byte check; files outside web root; size limit |
| M5-PRV-05 | P1 | Submit for review: `PROFILE_INCOMPLETE` with missing-item list; verification status | M5-PRV-04 | 4 | FR-PROV-07, API-2 | Checklist matches P04 design |
| M5-PRV-06 | P1 | Availability switch + capacity settings; `PROVIDER_NOT_ACCEPTING` | M5-PRV-01 | 3 | FR-PROV-05, 11, SM-5 | Switching off keeps open offers (SM-T39 later) |
| M5-TST-01 | P1 | Provider API tests + DB stats triggers check | M5-PRV-06 | 5 | DB-D | Reconciliation view empty after suite |

## M6 — Discovery API

**Goal:** Fast, honest nearby search. **Starts after:** M5. **Estimate:** 25 h ≈ 1.4 weeks (plan: 1.5 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M6-DSC-01 | P1 | Nearby search: two `ST_DWithin` conditions (search radius + provider service radius), filters (vehicle, fuel, service, open now) | M5 | 10 | FR-DISC-01…05 | EXPLAIN shows GiST index use; Colombo→Kandy fixture distances |
| M6-DSC-02 | P1 | Ranking (distance, open now, roadside, rating) + 'why matched' text; distances rounded, 'approx.' | M6-DSC-01 | 6 | FR-DISC-06…09, P4 | No ETA field anywhere in the response |
| M6-DSC-03 | P1 | Provider details + public reviews (first names only) | M6-DSC-01 | 4 | FR-DISC-07, FR-REV-05 | No phone of customers, no full names leaked |
| M6-PRF-01 | P1 | Performance test: 10 k providers, p95 < 300 ms on dev laptop | M6-DSC-02 | 5 | NFR-PERF-01 | k6/Gatling report saved in docs |

## M7 — Admin website (MVP-A)

**Goal:** Thymeleaf admin for verification, suspension, contacts and audit. **Starts after:** M5 (parallel with M8). **Estimate:** 33 h ≈ 1.9 weeks (plan: 1 wk).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M7-ADM-01 | P1 | Admin layout from the design system (bundle.css tokens), login, lockout | M3-AU-03 | 6 | A01, design system | Keyboard and contrast check (AA) |
| M7-ADM-02 | P1 | Verification queue + provider review (documents viewer, approve / reject with reason) | M5-PRV-05 | 8 | A03, A04, FR-ADMIN-02 | Audit row; provider notified via outbox |
| M7-ADM-03 | P1 | Users & providers search, suspend (with preview of affected requests) / reactivate | M7-ADM-01 | 8 | A05, FR-ADMIN-03, 08, SM-1 | Suspension rules wired once M9 exists (feature flag) |
| M7-ADM-04 | P1 | A12 Emergency & support contacts page | M4-CAT-02 | 5 | A12, UI-5, UI-7 | Cannot empty LK list; 'not yet verified' warning while dates empty |
| M7-ADM-05 | P1 | Catalogue management + audit log search | M7-ADM-01 | 6 | A10, A11, FR-ADMIN-05, 06 | Every admin write appears in audit log |

## M8 — Flutter app — MVP-A

**Goal:** Discovery app for customers and onboarding for providers, both themes, offline-safe basics. **Starts after:** M3–M6 (UI shells may start after M1). **Estimate:** 113 h ≈ 6.5 weeks (plan: 4 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M8-ENV-01 | P1 | Install Flutter SDK, Android Studio, Android SDK, emulator; `flutter doctor` clean (needs your approval for installs) | — | 4 | D9 | flutter doctor all green on your PC |
| M8-UI-01 | P1 | Theme from `tokens.json`: light (default) + dark ThemeData, Noto Sans + Sinhala/Tamil, **bundled** Material Symbols icons (no network font) | M8-ENV-01 | 8 | UI-1, UI-4, design system | Golden tests light/dark; icons render in airplane mode |
| M8-UI-02 | P1 | Component library: Button, EmergencyButton, ProviderCard, TextField, StatusChip, Banner, Countdown, BottomNav | M8-UI-01 | 12 | design system components | Widget tests incl. semantics labels and 200% text scale |
| M8-APP-01 | P1 | App shell, routing, API client (generated from OpenAPI), secure token storage, error mapping to friendly messages | M8-UI-01 | 10 | API, NFR-SEC | Refresh rotation handled; 401→login |
| M8-APP-02 | P1 | S01 splash, S02 onboarding, S07 login, S08 register (18+), S09 reset (flagged) | M8-APP-01 | 10 | FR-AUTH-* | Matches mockups; errors per API code |
| M8-APP-03 | P1 | S03 Home (visitor/member), S04 find, S05 results list + Google Maps, S06 details, call/directions intents | M8-APP-01 | 16 | FR-DISC-*, mockups S03–S06 | Visitor can search without account; 'approx.' distances |
| M8-APP-04 | P1 | S10/S11 vehicles, S22 profile & settings (Appearance: Light/Dark/System, language placeholder, support contacts hidden when empty) | M8-APP-01 | 8 | FR-VEH-*, FR-USER-*, UI-5 | Theme choice persists |
| M8-APP-05 | P1 | Provider onboarding P01–P05 (map pin + radius slider), P10 business profile | M8-APP-01 | 14 | FR-PROV-* | Matches P01 mockup |
| M8-OFF-01 | P1 | Offline cache: emergency list (bundled + cached, validated), last search results, catalogue, vehicles, last request state | M8-APP-03 | 8 | NFR-REL-03, 04, ET-02…05 | Airplane-mode tests ET-02, ET-03 pass |
| M8-APP-06 | P1 | S12 safety screen with server emergency numbers (bundled fallback, offline label) | M8-OFF-01 | 4 | FR-ASSIST-16, UI-3 | Works offline; 2 taps to call from Home |
| M8-TST-01 | P1 | Widget + golden tests for the 18 mockup screens built so far (light + dark) | M8-APP-06 | 8 | UI-4 | Goldens committed |
| M8-TST-02 | P1 | Accessibility pass: TalkBack, 200% font, contrast | M8-TST-01 | 4 | NFR-ACC-01, ET-17, ET-18 | Checklist signed |
| M8-TST-03 | P1 | Network tests ET-02…ET-07 on emulator profiles (EDGE, airplane) | M8-OFF-01 | 4 | emergency-journey-test | Results table updated |
| M8-REL-01 | P1 | MVP-A internal demo build on your phone | all M8 | 3 | Milestone ✅ | Demo checklist passed |

## M9 — Assistance requests (MVP-B core)

**Goal:** The request/attempt state machines, scheduler, and both apps' emergency flows. **Starts after:** MVP-A. **Estimate:** 112 h ≈ 6.4 weeks (plan: 3–4 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M9-REQ-01 | P1 | Request + attempt domain, transitions R1–R16 / A1–A5 as atomic conditional UPDATEs + optimistic locking | MVP-A | 16 | SM v1.0 §3–4 | SM-T01…T19 pass |
| M9-REQ-02 | P1 | Create request with Idempotency-Key, one active per customer, settings snapshot | M9-REQ-01 | 6 | FR-ASSIST-01…03, 13, BR-09, DB-C | Duplicate key returns same request; `ACTIVE_REQUEST_EXISTS` |
| M9-REQ-03 | P1 | Offer-next routine + eligibility (capacity, approved, accepting, radius) | M9-REQ-01 | 10 | SM §5, D1, D5 | SM-T22…T24, T26, T27, T40 |
| M9-REQ-04 | P1 | Schedulers (`FOR UPDATE SKIP LOCKED`): attempt timeout 2 min, request expiry 15 min | M9-REQ-03 | 8 | D2, D8 | SM-T20, T21 (100 runs), T25 |
| M9-REQ-05 | P1 | Accept / reject / cancel / status steps; provider-only completion; no backward steps | M9-REQ-01 | 8 | FR-ASSIST-04…11, SM-3…4 | SM-T29, T38 |
| M9-REQ-06 | P1 | Suspension handling: withdraw offers, replacement requests, support interventions; admin resolve (A06/A07) | M9-REQ-05, M7-ADM-03 | 14 | SM-1, FR-ADMIN-09 | SM-T33…T37; the Java suspension flow must match the SQL steps already proven by database tests 38–47 and 45a (`SuspensionRulesTest`, M2-DB-02) and is tested again here |
| M9-REQ-07 | P1 | Timeline API + `/assistance-requests/my` | M9-REQ-01 | 4 | FR-ASSIST-15 | Includes every attempt |
| M9-APP-01 | P1 | Customer flow S13–S18 incl. live countdown resynced from `expiresAt`, offline queue for send, reconnect banner | M9-REQ-07 | 20 | mockups S13–S18, ET-04…13 | Tap count 6 verified on device |
| M9-APP-02 | P1 | Provider flow P06–P08: dashboard, offer with loud alert and countdown, active job steps | M9-REQ-05 | 16 | mockups P06–P08 | `OFFER_NO_LONGER_AVAILABLE`, `PROVIDER_AT_CAPACITY` states shown |
| M9-TST-01 | P1 | Full SM test suite SM-T01…T40 + reconciliation (SM-T32) | M9-REQ-06 | 10 | SM §8 | All 40 pass in CI; 0 mismatches |

## M10 — Notifications and reviews

**Goal:** Push, inbox and reviews. **Starts after:** M9. **Estimate:** 30 h ≈ 1.7 weeks (plan: 1.5 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M10-NOT-01 | P1 | FCM integration via outbox channel, device tokens, retries | M9 | 8 | FR-NOTIF-01, SD-09 | At-least-once; dedupe on device; the push sender implements `notification.domain.OutboxSender` (from M2-BE-06): it must not take part in the dispatcher's database transaction and must not log payloads; retries, expiry and `FAILED` already come from the dispatcher |
| M10-NOT-02 | P1 | Notifications inbox S21 + deep links; polling fallback ~10 s on S17 | M10-NOT-01 | 8 | FR-NOTIF-02 | Works when push is blocked |
| M10-REV-01 | P1 | Reviews S19 + rating aggregates (triggers) + admin hide/unhide A09 | M9 | 8 | FR-REV-01…05, A09 | Stats reconciliation clean |
| M10-ADM-01 | P2 | A02 dashboard, A08 requests monitor | M9 | 6 | FR-ADMIN-04, 07 | Shows open interventions and reconciliation status |

## M11 — Hardening and deployment

**Goal:** Production-ready security, privacy, backups and hosting. **Starts after:** M10. **Estimate:** 36 h ≈ 2.1 weeks (plan: 2 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M11-SEC-01 | P1 | Security review: dependency scan, OWASP ZAP baseline, headers, secrets rotation plan | M10 | 8 | NFR-SEC-* | No high findings open |
| M11-PRV-01 | P1 | Account deletion + anonymisation flow; privacy policy page; data-safety inventory | M10 | 8 | FR-USER-03, AD-08, DB-G | Deletion test matches retention policy; the Java deletion/anonymisation flow follows §8.3 as already proven by database tests 33–36 (`AnonymisationRulesTest`, M2-DB-02) and is tested again here |
| M11-OPS-01 | P1 | Hosting cost comparison (2–3 providers), then VPS + HTTPS + Docker Compose prod — **needs your approval before any paid resource** | M10 | 10 | architecture hosting decision | Written comparison approved by you |
| M11-OPS-02 | P1 | Backups (daily) + one tested restore; uptime monitoring; log retention | M11-OPS-01 | 6 | NFR-REL-01, 02 | Restore drill recorded |
| M11-REL-01 | P1 | Signed release AAB (keystore kept by you, never in git) | M11-SEC-01 | 4 | Play requirements | AAB builds in CI with secrets from GitHub |

## M12 — Testing and Play Store

**Goal:** Real-world test with providers and a store release. **Starts after:** M11. **Estimate:** 39 h ≈ 2.2 weeks (plan: 2–4 wks).

| ID | Pri. | Task | Depends on | Est. (h) | Implements | Done when |
|---|---|---|---|---|---|---|
| M12-DATA-01 | P1 | **Verify emergency numbers against official Sri Lankan sources**; set source + last-verified date in A12 | M11 | 3 | UI-7, FR-ADMIN-10 | Each row has an official source and date |
| M12-DATA-02 | P1 | **You provide** support phone + WhatsApp; enter in A12 | — | 1 | UI-5 | Support banner shows real contacts |
| M12-BRD-01 | P1 | Name and trademark check (Sri Lanka) + Google Play name availability for 'AutoRescue' | — | 3 | UI-6 | Result recorded; fallback name ready if needed |
| M12-TST-01 | P1 | Field test with onboarded garages in Colombo (5–10 providers) | M11 | 16 | plan §3.1 | Issues triaged |
| M12-TST-02 | P1 | Re-run emergency journey test ET-01…ET-22 on 2 real phones (one low-end) | M12-TST-01 | 6 | emergency-journey-test | All pass |
| M12-STR-01 | P1 | Store listing (screens from mockups/app), Data safety form, closed testing track (Google's testing period) | M11-REL-01 | 8 | Play policy | Closed test running |
| M12-REL-01 | P1 | Production release (your explicit approval) | M12-STR-01 | 2 | — | Live on Play Store |

## Things only you can do (tracked here so nothing blocks late)

| When | What | Task |
|---|---|---|
| Start of M8 | Approve Flutter / Android Studio installs (UAC) | M8-ENV-01 |
| M11 | Approve the hosting choice and any paid resource | M11-OPS-01 |
| M11 | Create and keep the Android signing key (never in git) | M11-REL-01 |
| Before M12 | Provide real support phone + WhatsApp numbers | M12-DATA-02 |
| M12 | Approve the Play Console account, store listing and production release | M12-STR-01, M12-REL-01 |
| From now | Talk to garages in Colombo (provider onboarding is the slowest part) | plan §3.1 |
