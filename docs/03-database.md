# AutoRescue — Database Design

| | |
|---|---|
| **Document** | `docs/03-database.md` (+ `docs/03-database-schema-draft.sql`) |
| **Version** | **1.6** (1.2 approved 2026-12-09: DB-A…DB-G; SM-1; UI-5/UI-7; 1.3: §10 migration plan as built in M2-DB-01; 1.4: `doc_type` widened by V3, M2-DB-02; 1.5: §9 database tests automated, M2-DB-02 complete) |
| **Date** | 2026-12-10 |
| **Consistent with** | SRS v1.0.1 · use cases v1.0 · activity diagrams v1.0 · sequence diagrams v1.0 · architecture v1.0 |
| **Validated** | The full schema was created on PostgreSQL 16 + PostGIS 3.4 with Colombo sample data, and **47 tests passed**, including real two-session races on provider capacity and on suspension versus acceptance (§9). The target is PostgreSQL 17 + PostGIS 3.5, and every feature used exists in both |

### Change log
| Version | Date | Change |
|---|---|---|
| 1.6 | 2026-12-10 | M2-BE-05: the developer's local database was migrated for the first time (V1–V3, after a verified backup); §10 updated |
| 1.5 | 2026-12-10 | M2-DB-02 complete: §9 rewritten. All M1 database tests (1–47 + UI-7) are automated JUnit + Testcontainers tests on the real migrations, plus DB-12a, DB-45a and a schema-wide CHECK-length guard; 142/142 backend tests green. Original M1 results kept as §9.2 |
| 1.4 | 2026-12-09 | M2-DB-02 found a defect: `provider_verification_documents.doc_type` was `varchar(20)`, but its CHECK allows `BUSINESS_REGISTRATION` (21 characters), so that type could never be stored. Fixed by Flyway **V3** (`varchar(30)`), approved by the owner; draft updated. Allowed values and API unchanged. New schema-wide guard test: no CHECK may allow a value longer than its column |
| 1.3 | 2026-12-09 | M2-DB-01 (decision A1): §10 rewritten. V1 = complete structure (26 tables), V2 = Sri Lanka emergency numbers, V3+ = later changes; tested against the draft with 0 differences. No change to the schema itself |
| 1.2 | 2026-12-09 | UI-5/UI-7: `emergency_contacts` (seeded for Sri Lanka) and `support_contacts` (empty until the owner provides details), with validation and a never-empty rule (§5.7); 9 more checks |
| 1.1 | 2026-12-09 | SM-1: three admin/support close reasons, replacement-request link, support-intervention flag, capacity trigger refuses non-APPROVED providers (§5.6); 10 more tests (§9) |
| 1.0 | 2026-12-09 | DB-A provider capacity (§5.4) · DB-D derived statistics with triggers and reconciliation (§5.5) · DB-E/DB-G data classification, retention and anonymisation (§8) · re-validated: 37 tests (§9) |
| 0.1 | 2026-12-09 | First draft |


> **What this document decides.** Every table, column, relationship, rule and index of the AutoRescue database. The database is the last line of defence: even if the Java code has a bug, the database refuses data that breaks a business rule (for example a second active request). In M2–M10 this design becomes **Flyway migrations**, small numbered SQL files that build the database step by step (§10). No application code is written in this step.

**Legend:** 🟢 **MVP-A** (discovery) · 🔵 **MVP-B** (assistance) · ⚪ **Future** (designed for, not built now).

---

## 1. Key decisions explained simply

| # | Decision | In plain words | Why |
|---|---|---|---|
| DB-01 | **UUIDs** for user-facing rows (users, vehicles, providers, requests…); small numbers for lookup lists (categories, services…) | A UUID is a long random id like `3f0e8c1a-…`. It can't be guessed, so nobody can try `/requests/124` to peek at someone else's request | Security (NFR-SEC-04). Lookup lists are small and public, so simple numbers are fine |
| DB-02 | **Status values stored as text with a `CHECK` list** (for example `status IN ('PENDING','ACCEPTED',…)`) instead of PostgreSQL `ENUM` types | The database only accepts listed words. Adding a new status later is a one-line migration | PostgreSQL enums are hard to change later and awkward with JPA. CHECK lists give the same protection |
| DB-03 | **`timestamptz` (UTC) for all times** | Every time is stored as a precise moment. The app shows it in Sri Lankan time | No time-zone mistakes when expanding abroad (C-05) |
| DB-04 | **Customers and providers are both rows in `users`**, distinguished by `role`. A provider's *business* is a separate `providers` row | One account, one role (D4). "Garage", "mobile mechanic" and so on are values of `providers.provider_type` | Login and security work the same for everyone. Business data stays separate from personal data |
| DB-05 | **`geography(Point, 4326)` for locations**, with a **spatial (GiST) index** | "geography" means PostGIS measures real distances on the Earth's surface, in metres. The index lets it find nearby providers without checking every row | Correct distances (Colombo→Kandy = 95.2 km in M0). Fast search (NFR-PERF-02) |
| DB-06 | **Rules enforced by the database itself:** foreign keys, `CHECK`s, and **partial unique indexes** | A *partial unique index* means "unique, but only among rows that match a condition". For example: only one request **per customer** may be in an *active* status | Bugs and race conditions can't break the rules (approved condition 3) |
| DB-07 | **Soft delete** for users and vehicles (`deleted_at`), **never** for requests | Rows referenced by history are marked deleted and anonymised, not physically removed | Request history and reviews stay intact (FR-USER-04) |
| DB-08 | **Snapshots** on requests: vehicle details (`vehicle_snapshot`, JSON) and the timeout settings in force at creation | A request remembers what the vehicle and the rules were *at that time* | Editing a vehicle, or changing the 2-minute setting, never changes requests already in progress (BR-03) |
| DB-09 | **Derived statistics on `providers`** (active jobs, offers accepted, rejected, timed out, rating average and count), **maintained only by database triggers** and **checked nightly against the original records** | A cached summary. The original requests, offers and reviews remain the truth, and the summary is rebuilt from them if it ever disagrees | Fast ranking and capacity checks (BR-01, DB-A) without risking wrong numbers (DB-D, §5.5) |
| DB-10 | **Protected history and audit:** triggers forbid **editing** `request_status_history` and `admin_audit_log`, and allow **deleting** a row only once it's older than the retention period | History can't be changed, even by a bug, but it isn't kept forever either | Trustworthy audit (FR-ADMIN-06, BR-12) **and** privacy (DB-E, §8) |
| DB-11 | **Secrets stored only as hashes** (refresh tokens, reset tokens, passwords) | The database stores a fingerprint, never the token itself. A stolen database copy can't be used to log in | NFR-SEC-02/03, FR-AUTH-08 |
| DB-12 | **Nothing extra:** no separate customers table, no enum types, no stored procedures for business logic. **Exactly four small trigger functions**, each guarding one rule the database must never get wrong: capacity count, offer counters, rating recount, protected history | Business rules and transitions live in Java (ADR-06). The database protects invariants | Simple for one developer, but the numbers and limits can't be broken by a forgotten line of code |
| DB-13 | **Status values validated twice** (DB-F): the database accepts only listed values (`CHECK`), and the backend's transition table decides which **changes** are allowed and by whom | The database stops impossible values. The backend stops impossible steps (for example ACCEPTED → COMPLETED) | Defence in depth |

---

## 2. Overview: all entities and relationships

```mermaid
erDiagram
  users ||--o{ refresh_tokens : "has sessions"
  users ||--o{ password_reset_tokens : "requests resets"
  users ||--o{ device_tokens : "registers phones"
  users ||--o{ vehicles : "owns (customer)"
  users ||--o| providers : "operates (provider)"
  users ||--o{ assistance_requests : "creates (customer)"
  users ||--o{ notifications : receives
  users ||--o{ outbox_messages : "is recipient of"
  users ||--o{ admin_audit_log : "performs (admin)"
  users ||--o{ reviews : "writes (customer)"

  vehicle_categories ||--o{ vehicles : classifies
  fuel_types ||--o{ vehicles : powers
  vehicle_brands ||--o{ vehicle_models : makes
  vehicle_brands ||--o{ vehicles : "brand of"
  vehicle_models |o--o{ vehicles : "model of"
  vehicle_categories |o--o{ vehicle_models : "typical category"

  providers ||--o{ provider_services : offers
  services ||--o{ provider_services : "offered in"
  providers ||--o{ provider_vehicle_compatibility : supports
  vehicle_categories ||--o{ provider_vehicle_compatibility : "category"
  fuel_types |o--o{ provider_vehicle_compatibility : "fuel (NULL = all)"
  providers ||--o{ provider_operating_hours : "opens on"
  providers ||--o{ provider_verification_documents : submits

  problem_types ||--o{ problem_type_services : "is solved by"
  services ||--o{ problem_type_services : solves

  vehicles ||--o{ assistance_requests : "involved in"
  problem_types ||--o{ assistance_requests : describes
  services ||--o{ assistance_requests : "service needed"
  providers ||--o{ assistance_requests : "selected first"
  providers |o--o{ assistance_requests : "assigned after accept"
  assistance_requests ||--|{ assistance_request_attempts : "offered through"
  providers ||--o{ assistance_request_attempts : "receives offer"
  assistance_requests ||--|{ request_status_history : "logs changes"
  assistance_requests ||--o| reviews : "reviewed once"
  providers ||--o{ reviews : "is rated"
  notifications |o--o{ outbox_messages : "delivered by"
```

**How to read the cardinality symbols:** `||` = exactly one, `o|` = zero or one, `o{` = zero or many, `|{` = one or many. For example, `users ||--o| providers` means each provider belongs to exactly one user, and a user has zero or one provider profile.

---

## 3. Detailed ER diagrams

### 3.1 Identity, sessions and security (🟢 MVP-A, reset 🔵 MVP-B)

```mermaid
erDiagram
  users {
    uuid id PK
    varchar role "CUSTOMER | PROVIDER | ADMIN"
    varchar status "ACTIVE | SUSPENDED | DELETED"
    varchar full_name
    citext email UK "case-insensitive"
    varchar phone "NULL only when DELETED"
    varchar password_hash "BCrypt/Argon2"
    int token_version "bumped to revoke sessions"
    char country_code "default LK"
    varchar locale "default en"
    boolean age_confirmed "must be true (18+)"
    varchar terms_version
    timestamptz terms_accepted_at
    varchar suspended_reason
    timestamptz last_login_at
    timestamptz created_at
    timestamptz updated_at
    timestamptz deleted_at "set only when DELETED"
  }
  refresh_tokens {
    uuid id PK
    uuid user_id FK
    uuid family_id "one login = one family"
    char token_hash UK "SHA-256, never the raw token"
    timestamptz issued_at
    timestamptz expires_at
    timestamptz used_at "set when rotated"
    timestamptz revoked_at
    varchar revoke_reason "LOGOUT | ROTATED | REUSE_DETECTED | ..."
  }
  password_reset_tokens {
    uuid id PK
    uuid user_id FK
    char token_hash UK
    timestamptz created_at
    timestamptz expires_at "created_at + 30 min"
    timestamptz used_at "single use"
  }
  device_tokens {
    uuid id PK
    uuid user_id FK
    varchar fcm_token UK
    varchar platform "ANDROID | IOS"
    timestamptz created_at
    timestamptz last_seen_at
  }
  users ||--o{ refresh_tokens : has
  users ||--o{ password_reset_tokens : has
  users ||--o{ device_tokens : has
```

**How session revocation uses this** (architecture §5.9): on reuse detection, password change, suspension or deletion, all of the user's `refresh_tokens` get `revoked_at = now()` (immediate), **and** `users.token_version` is increased, which stops access tokens within ≤ 30 s.

### 3.2 Catalogue, vehicles and providers (🟢 MVP-A)

```mermaid
erDiagram
  vehicle_categories {
    smallint id PK
    varchar code UK "CAR, MOTORCYCLE, THREE_WHEELER, VAN, LORRY, BUS"
    varchar name
    boolean active
  }
  fuel_types {
    smallint id PK
    varchar code UK "PETROL, DIESEL, HYBRID, PLUG_IN_HYBRID, ELECTRIC, LPG_CNG"
    varchar name
    boolean active
  }
  vehicle_brands {
    int id PK
    varchar name UK
    boolean active
  }
  vehicle_models {
    int id PK
    int brand_id FK
    smallint category_id FK "optional hint"
    varchar name "UK with brand"
    boolean active
  }
  services {
    smallint id PK
    varchar code UK
    varchar name
    boolean is_roadside
    boolean active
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
  vehicles {
    uuid id PK
    uuid owner_user_id FK
    smallint category_id FK
    smallint fuel_type_id FK
    int brand_id FK
    int model_id FK "nullable"
    varchar model_other "if model not listed"
    smallint manufacture_year
    varchar registration_number "optional"
    varchar transmission "MANUAL | AUTOMATIC | OTHER"
    varchar nickname
    varchar notes
    timestamptz deleted_at "soft delete"
  }
  providers {
    uuid id PK
    uuid owner_user_id FK, UK "one profile per account"
    varchar business_name
    varchar provider_type "GARAGE | MOBILE_MECHANIC | TOWING | BATTERY | TYRE | OTHER"
    varchar phone "NULL only when CLOSED"
    varchar address_line "NULL only when CLOSED"
    varchar city
    varchar district
    geography location "Point 4326, GiST index"
    numeric service_radius_km "0 < r <= 100"
    boolean offers_roadside
    boolean accepting_requests
    varchar verification_status "DRAFT | PENDING | APPROVED | REJECTED | SUSPENDED | CLOSED"
    smallint max_concurrent_jobs "capacity, default 1 (DB-A)"
    smallint active_jobs "derived, trigger-maintained, <= capacity"
    varchar rejection_reason
    timestamptz submitted_at
    timestamptz verified_at
    uuid verified_by FK "admin"
    varchar time_zone "Asia/Colombo"
    numeric rating_avg "derived"
    int rating_count "derived"
    int offers_accepted "derived"
    int offers_rejected "derived"
    int offers_timed_out "derived"
  }
  provider_services {
    uuid provider_id PK, FK
    smallint service_id PK, FK
  }
  provider_vehicle_compatibility {
    bigint id PK
    uuid provider_id FK
    smallint category_id FK
    smallint fuel_type_id FK "NULL = all fuel types"
  }
  provider_operating_hours {
    bigint id PK
    uuid provider_id FK
    smallint day_of_week "1 = Monday ... 7 = Sunday"
    boolean open_24h
    time opens_at
    time closes_at "earlier than opens_at = past midnight"
  }
  provider_verification_documents {
    uuid id PK
    uuid provider_id FK
    varchar doc_type
    varchar storage_key UK "random file name"
    varchar content_type "pdf | jpeg | png"
    int size_bytes "max 5 MB"
    varchar status
    uuid reviewed_by FK
  }
  vehicle_brands ||--o{ vehicle_models : makes
  vehicle_categories ||--o{ vehicles : ""
  fuel_types ||--o{ vehicles : ""
  vehicle_brands ||--o{ vehicles : ""
  vehicle_models |o--o{ vehicles : ""
  problem_types ||--o{ problem_type_services : ""
  services ||--o{ problem_type_services : ""
  providers ||--o{ provider_services : ""
  services ||--o{ provider_services : ""
  providers ||--o{ provider_vehicle_compatibility : ""
  vehicle_categories ||--o{ provider_vehicle_compatibility : ""
  fuel_types |o--o{ provider_vehicle_compatibility : ""
  providers ||--o{ provider_operating_hours : ""
  providers ||--o{ provider_verification_documents : ""
```

**Electric vehicles** are not a separate category: an electric van is `category = VAN` + `fuel_type = ELECTRIC`. A provider row `(VAN, NULL)` means "vans of every fuel type", and `(CAR, ELECTRIC)` means "electric cars only". The unique constraint uses `NULLS NOT DISTINCT`, so "all fuel types" can't be entered twice.

### 3.3 Emergency assistance and offers (🔵 MVP-B)

```mermaid
erDiagram
  assistance_requests {
    uuid id PK
    uuid customer_user_id FK
    uuid vehicle_id FK
    jsonb vehicle_snapshot "vehicle as it was"
    smallint problem_type_id FK
    smallint service_id FK
    varchar description "max 500"
    geography location "exact; revealed after accept"
    int location_accuracy_m
    varchar location_note
    uuid selected_provider_id FK "customer's first choice"
    uuid assigned_provider_id FK "NULL until accepted"
    boolean auto_fallback
    varchar status "9 values, see state machine"
    varchar close_reason "NO_ELIGIBLE_PROVIDER | MAX_ATTEMPTS | ... | CANCELLED_BY_ADMIN | REASSIGNED_BY_ADMIN | CLOSED_BY_SUPPORT"
    uuid replaces_request_id FK "SM-1 replacement link, UK"
    varchar intervention_status "NONE | OPEN | RESOLVED"
    varchar intervention_reason "PROVIDER_SUSPENDED | CUSTOMER_SUSPENDED"
    varchar cancel_reason
    int attempt_timeout_seconds "snapshot: 120"
    smallint max_attempts "snapshot: 5"
    smallint attempt_count
    timestamptz expires_at "created_at + 15 min"
    uuid idempotency_key "UK with customer"
    timestamptz accepted_at
    timestamptz closed_at "set when final"
    int version "optimistic lock"
    timestamptz created_at
  }
  assistance_request_attempts {
    uuid id PK
    uuid request_id FK
    uuid provider_id FK "UK with request"
    smallint attempt_no "UK with request"
    varchar status "OFFERED | ACCEPTED | REJECTED | TIMED_OUT | WITHDRAWN"
    varchar selection "CUSTOMER_SELECTED | AUTO_NEXT"
    numeric distance_km
    numeric rank_score
    timestamptz offered_at
    timestamptz expires_at "min(offered + 2 min, request expiry)"
    timestamptz responded_at "NULL while OFFERED"
    varchar reject_reason
    varchar withdraw_reason "REQUEST_CANCELLED | REQUEST_EXPIRED | PROVIDER_SUSPENDED | PROVIDER_AT_CAPACITY"
  }
  request_status_history {
    bigint id PK
    uuid request_id FK
    varchar from_status
    varchar to_status
    varchar actor_type "CUSTOMER | PROVIDER | SYSTEM | ADMIN"
    uuid actor_user_id FK "NULL for SYSTEM"
    varchar reason_code "code only, no personal data"
    timestamptz created_at "protected"
  }
  reviews {
    uuid id PK
    uuid request_id FK, UK "one per request"
    uuid provider_id FK
    uuid customer_user_id FK
    smallint rating "1..5"
    varchar comment "max 1000"
    varchar status "VISIBLE | HIDDEN"
    uuid hidden_by FK
  }
  assistance_requests ||--|{ assistance_request_attempts : "offered through"
  assistance_requests ||--|{ request_status_history : logs
  assistance_requests ||--o| reviews : "reviewed once"
```

### 3.4 Notifications, outbox and audit (🔵 MVP-B; audit 🟢 MVP-A)

```mermaid
erDiagram
  notifications {
    uuid id PK
    uuid user_id FK
    varchar type "OFFER_CREATED, REQUEST_ACCEPTED, ..."
    varchar title
    varchar body
    jsonb data "ids for deep links"
    timestamptz read_at
    timestamptz created_at
  }
  outbox_messages {
    uuid id PK
    varchar channel "PUSH | EMAIL"
    varchar type
    uuid recipient_user_id FK
    uuid notification_id FK "nullable"
    jsonb payload
    varchar status "PENDING | SENT | FAILED | EXPIRED"
    smallint attempts
    timestamptz next_attempt_at "retry schedule"
    timestamptz expires_at "do not send after"
    varchar last_error
    timestamptz sent_at
  }
  admin_audit_log {
    bigint id PK
    uuid admin_user_id FK
    varchar action "APPROVE_PROVIDER, SUSPEND_USER, ..."
    varchar target_type
    varchar target_id
    varchar reason
    jsonb details
    timestamptz created_at "protected, deletable after retention"
  }
  notifications |o--o{ outbox_messages : "delivered by"
```

---

## 4. Table catalogue

| # | Table | Module | Release | Purpose | Delete rule |
|---|---|---|---|---|---|
| 1 | `users` | user | 🟢 | Every account: customer, provider or admin | Soft delete + anonymise |
| 2 | `refresh_tokens` | auth | 🟢 | Mobile sessions (hashed, rotating) | Cascade with user; purged after expiry |
| 3 | `password_reset_tokens` | auth | 🔵 | Single-use reset links (hashed, 30 min) | Cascade; purged after expiry |
| 4 | `device_tokens` | notification | 🔵 | FCM tokens per phone | Cascade |
| 5 | `vehicle_categories` | catalog | 🟢 | 6 body types | Deactivate, never delete |
| 6 | `fuel_types` | catalog | 🟢 | 6 powertrains | Deactivate |
| 7 | `vehicle_brands` | catalog | 🟢 | Toyota, Suzuki, Bajaj… | Deactivate |
| 8 | `vehicle_models` | catalog | 🟢 | Aqua, Wagon R, RE 4S… | Deactivate |
| 9 | `services` | catalog | 🟢 | Tyre repair, towing… | Deactivate |
| 10 | `problem_types` | catalog | 🔵 | Flat tyre, battery failure… | Deactivate |
| 11 | `problem_type_services` | catalog | 🔵 | Which services solve which problem | Cascade with problem |
| 12 | `vehicles` | vehicle | 🟢 | Customer vehicles | Soft delete |
| 13 | `providers` | provider | 🟢 | Business profile, location, capacity, derived statistics | Never physically deleted. `CLOSED` + anonymised on account deletion |
| 14 | `provider_services` | provider | 🟢 | Services offered | Cascade |
| 15 | `provider_vehicle_compatibility` | provider | 🟢 | Supported category + fuel pairs | Cascade |
| 16 | `provider_operating_hours` | provider | 🟢 | Weekly hours | Cascade |
| 17 | `provider_verification_documents` | provider | 🟢 | Document metadata (files in private storage) | Cascade; retention job deletes |
| 18 | `assistance_requests` | assistance | 🔵 | One breakdown request | **Restrict**: history is kept |
| 19 | `assistance_request_attempts` | assistance | 🔵 | Each offer to one provider | Restrict |
| 20 | `request_status_history` | assistance | 🔵 | Every request status change (codes only) | Protected. Deleted with its request after retention |
| 21 | `reviews` | review | 🔵 | One rating per completed request | Restrict |
| 22 | `notifications` | notification | 🔵 | In-app inbox | Cascade; 90-day retention |
| 23 | `outbox_messages` | notification | 🔵 | Reliable push and email delivery | Purged after sending |
| 24 | `admin_audit_log` | admin | 🟢 | Admin actions | Protected. Deleted after retention (3 years, provisional) |
| 25 | `emergency_contacts` | catalog | 🟢 | Per-country emergency numbers (UI-7) | Deactivate; never all |
| 26 | `support_contacts` | catalog | 🟢 | AutoRescue support phone, WhatsApp, email (UI-5) | Deactivate |

**⚪ Future tables** (designed for, not created now): `service_areas` (polygon areas), `review_reports`, `complaints`, `payments`, `provider_staff`, `terms_acceptances` (full acceptance history; MVP stores the latest version on `users`), `rate_limit_buckets` (only if a second server is added, architecture §5.8), translation tables for Sinhala and Tamil catalogue names.

---

## 5. How the business rules are protected

### 5.1 Rules enforced by the database (tested in §9)

| Rule | Database protection | SRS |
|---|---|---|
| One active request per customer | `UNIQUE (customer_user_id) WHERE status IN ('PENDING','ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS')` | BR-09 |
| No duplicate request from retries | `UNIQUE (customer_user_id, idempotency_key)` | FR-ASSIST-13 |
| Only one open offer per request | `UNIQUE (request_id) WHERE status = 'OFFERED'` | BR-07 |
| Same provider never offered twice | `UNIQUE (request_id, provider_id)` | BR-07 |
| **No conflicting assignment** | `UNIQUE (request_id) WHERE status = 'ACCEPTED'` on attempts, **plus** a single `assigned_provider_id` column, **plus** `CHECK`: accepted-or-later ⇔ assigned provider present, PENDING ⇔ none | D1, BR-08 |
| Final states always have `closed_at` | `CHECK ((status in final states) = (closed_at IS NOT NULL))` | BR-12 |
| Attempt deadline after offer time; open attempts have no response time | `CHECK`s on attempts | BR-03 |
| Withdrawn offers say why | `CHECK ((status='WITHDRAWN') = (withdraw_reason IS NOT NULL))` | AD-06 |
| One review per request, rating 1–5 | `UNIQUE (request_id)`, `CHECK (rating BETWEEN 1 AND 5)` | BR-11 |
| One provider profile per account | `UNIQUE (owner_user_id)` | FR-PROV-01 |
| Unique email, ignoring case | `citext` + `UNIQUE` | FR-AUTH-02 |
| 18+ confirmed | `CHECK (age_confirmed)` + terms version and time `NOT NULL` | FR-AUTH-10 |
| Document type and 5 MB limit | `CHECK`s | FR-PROV-06 |
| History and audit can't be altered, and can only be deleted after retention | Triggers `forbid_update` / `allow_delete_after_retention` | BR-12, FR-ADMIN-06, DB-E |
| **Provider never exceeds capacity** | `CHECK (active_jobs <= max_concurrent_jobs)` + trigger keeping `active_jobs` exact | DB-A |
| Active accounts and live providers always have contact details | `CHECK (status = 'DELETED' OR phone IS NOT NULL)`; same for `CLOSED` providers | DB-G |

### 5.2 Rules enforced by the application (the database can't easily express them)

| Rule | Where | Why not in the database |
|---|---|---|
| Attempt deadline ≤ request expiry, i.e. `min(now + 2 min, expires_at)` | `OfferSvc` sets `expires_at` | A CHECK can't look at another table's row |
| Legal status transitions and who may make them | `assistance.domain` transition table (ADR-06) | Needs actor and role, which is application context |
| `assigned_provider_id` matches the accepted attempt's provider | Same transaction in `OfferSvc.accept` | Would need a trigger. Covered by the conditional UPDATE + unique index |
| Manufacture year ≤ next year | Validation | The current year changes, while a CHECK is fixed |

### 5.3 The atomic transition pattern (approved condition 3)

Every status change is a **conditional UPDATE**: it only succeeds if the row is still in the expected state. Tested in §9:

```sql
UPDATE assistance_request_attempts
   SET status = 'ACCEPTED', responded_at = now()
 WHERE request_id = :requestId AND provider_id = :me
   AND status = 'OFFERED' AND expires_at > now();
-- 1 row  → this provider won; continue in the same transaction
-- 0 rows → already timed out / withdrawn / not yours → 409 OFFER_NO_LONGER_AVAILABLE
```

The scheduler's timeout uses the same `WHERE status = 'OFFERED'` condition. Whichever commits first wins, and the other updates 0 rows and stops. The test in §9 shows "accept = 1 row, late timeout = 0 rows".

### 5.4 Provider capacity (DB-A)

**In plain words:** every provider has a **capacity**, the number of jobs they can handle at the same time. Individual mechanics keep the default of **1**. A towing company with three trucks can set **3** (allowed range 1–20). The database counts each provider's accepted, unfinished jobs and **refuses to go above the capacity**, even when two customers' requests are accepted at the same instant.

| Column | Meaning | Who changes it |
|---|---|---|
| `providers.max_concurrent_jobs` | Capacity (default 1, range 1–20) | The provider, in their profile. It can't be set below their current number of active jobs |
| `providers.active_jobs` | How many requests are currently `ACCEPTED`, `ON_THE_WAY`, `ARRIVED` or `IN_PROGRESS` for this provider | **Only** the trigger `trg_requests_active_jobs`. Never the Java code |
| `providers.accepting_requests` | The provider's own on/off switch | The provider, at any time (FR-PROV-05) |

**How it works:**
1. When a request becomes `ACCEPTED`, the trigger adds 1 to the provider's `active_jobs`, **in the same transaction**. When the job ends (`COMPLETED`, or `CANCELLED` after acceptance), it subtracts 1.
2. The rule `CHECK (active_jobs <= max_concurrent_jobs)` makes the database refuse the acceptance that would exceed the capacity.
3. Two acceptances at the same moment can't both slip through: the second one has to **wait** for the first to finish (both update the same provider row), then sees the new count and is refused. **Tested with two real concurrent sessions (§9, test 21).**
4. Retries and failures can't miscount: the counting happens inside the transaction, so a rolled-back transaction rolls back the count too.

**What the user experiences:**
- **Matching (emergency mode)** only offers requests to providers with free capacity (`active_jobs < max_concurrent_jobs`), so a full provider isn't even asked.
- **If capacity fills between the offer and the tap on Accept** (for example the provider accepted another job a moment earlier), the acceptance is refused with the new error **`409 PROVIDER_AT_CAPACITY`**. The system then immediately marks that offer `WITHDRAWN` (reason `PROVIDER_AT_CAPACITY`) and offers the request to the next provider, so the customer doesn't wait for the 2-minute timeout.
- Discovery (searching and calling) is unaffected, because capacity only applies to assistance requests.

### 5.5 Derived statistics vs. original records (DB-D)

**In plain words:** some numbers on the provider row are a **summary** kept for speed. The **truth** is always the original records. If the summary ever disagrees with the originals, the originals win and the summary is corrected.

| Data | Type | Source of truth | How the summary is kept correct |
|---|---|---|---|
| `assistance_requests`, `assistance_request_attempts`, `reviews`, `request_status_history` | **Authoritative records** | Themselves | Constraints (§5.1) |
| `providers.active_jobs` | **Derived** | Count of the provider's active requests | Trigger on requests (§5.4) |
| `providers.offers_accepted / offers_rejected / offers_timed_out` | **Derived** | Count of the provider's attempts by status | Trigger on attempts: +1/−1 on every status change, insert and delete |
| `providers.rating_avg / rating_count` | **Derived** | `VISIBLE` reviews | Trigger on reviews: **full recount** from the reviews table each time |
| Ranking score, open-now, "why matched" | Computed per search, **never stored** | The above | — |

**No duplicate counting:** counts change only when a row's **status actually changes**, inside the same transaction. A retried request that changes nothing (the conditional UPDATE matches 0 rows) changes no count, and a rolled-back transaction leaves no count behind. **Tested (§9, tests 24–25).**

**Reconciliation:** the view `v_provider_stats_mismatch` recalculates every derived number from the original records and lists any provider whose stored numbers differ. A nightly **`ReconciliationJob`** (03:30 Asia/Colombo):
1. reads the view;
2. if rows are found, **logs a warning** (an alert from M11), writes an audit entry, and **corrects the stored values from the original records**;
3. normally finds nothing. A mismatch means a bug to investigate.

Tested by deliberately corrupting a counter: detected and corrected (§9, tests 28–30). Admins can also run it on demand from the admin website (M7).

> **Retention and statistics:** when old records are deleted under the retention policy (§8), the same triggers subtract them. The statistics therefore always describe the records that still exist, roughly the **last 3 years**, which is also fairer to providers who have improved.

### 5.6 Suspension and support interventions (SM-1)

**In plain words:** when an admin suspends an account, the database helps make sure **no customer is left without help** and **no suspended provider can take a job**.

| Addition | Purpose |
|---|---|
| Close reason `CANCELLED_BY_ADMIN` | An **unaccepted** request of a suspended customer was cancelled |
| Close reason `REASSIGNED_BY_ADMIN` | An **accepted** job was moved to a replacement request (provider suspended, or a support decision) |
| Close reason `CLOSED_BY_SUPPORT` | An **ongoing** job was completed or cancelled by a support decision |
| `replaces_request_id` (unique) | Links a replacement request to the one it replaces. At most one replacement each |
| `intervention_status` (`NONE`/`OPEN`/`RESOLVED`), `intervention_reason`, opened and resolved times | Marks an ongoing job that support must handle instead of the system cancelling it. A `CHECK` keeps the fields consistent |
| Capacity trigger: **only `APPROVED` providers** can gain a job | Even if a suspension and an acceptance happen at the same instant, the database refuses a job for a suspended provider (`PROVIDER_NOT_ACTIVE`). Tested in both orders with two real sessions |
| Index on open interventions | The admin website's "Needs support" queue |

The full rules (what happens in each state) are in `docs/04-request-state-machine.md` §3.2.

### 5.7 Emergency numbers and support contacts (UI-5, UI-7)

| Table | Columns | Rules |
|---|---|---|
| `emergency_contacts` | country, service code, name, phone (digits only, 3–15), description, **source**, **last-verified date**, order, active, who/when updated | One row per service per country. **A country that has emergency numbers can never be left with none:** a deferred trigger checks at commit, so an admin can still replace the whole list in one transaction. Admin edits are audited (`admin_audit_log`) |
| `support_contacts` | country, channel (`PHONE`/`WHATSAPP`/`EMAIL`), value, label, order, active | Phone and WhatsApp in international format (`+94…`), email checked. **Seeded empty**: the real details come from the owner before launch |

Seed data (Sri Lanka, verified 2026-12-09 from public sources, **re-verified against official sources before launch**): Police **119**, Ambulance (Suwa Seriya) **1990**, Fire and rescue **110**.

**Tested:** invalid number refused · missing source refused · duplicate service refused · deleting or deactivating all numbers refused at commit · replacing the list in one transaction allowed · support WhatsApp not in international format refused · valid international number accepted.

---

## 6. Timeouts and expiry in the data

| Setting | Where it's stored | Value at creation |
|---|---|---|
| Provider response timeout (2 min) | `assistance_requests.attempt_timeout_seconds` (snapshot) → each `attempt.expires_at` | `120` |
| Overall request expiry (15 min) | `assistance_requests.expires_at` | `created_at + 15 min` |
| Maximum attempts (5) | `assistance_requests.max_attempts` (snapshot) | `5` |

**Why snapshot the settings on the request:** if you later change the timeout to 3 minutes, requests already in progress keep the rules they started with, so customers aren't surprised mid-rescue. The scheduler finds due rows quickly using two small partial indexes: `ix_attempts_timeout_sweep (expires_at) WHERE status='OFFERED'` and `ix_requests_expiry_sweep (expires_at) WHERE status='PENDING'`.

---

## 7. Location storage and nearby search (PostGIS)

- `providers.location` and `assistance_requests.location` are `geography(Point, 4326)`: longitude/latitude in the GPS coordinate system (WGS 84).
- **GiST spatial index on approved providers only** (`ix_providers_location_approved … WHERE verification_status = 'APPROVED'`). It's smaller because pending and rejected providers are never searched, so it's faster. EXPLAIN confirmed the search uses it (§9).

**Discovery query** (finds providers inside **both** the customer's radius and the provider's own radius; FR-DISC-03):

```sql
SELECT p.id, p.business_name, p.phone, p.rating_avg, p.rating_count,
       p.offers_accepted, p.offers_rejected, p.offers_timed_out,
       ST_Distance(p.location, :point) AS distance_m
FROM providers p
WHERE p.verification_status = 'APPROVED'
  AND ST_DWithin(p.location, :point, :searchRadiusM)                 -- (1) uses the GiST index
  AND ST_DWithin(p.location, :point, p.service_radius_km * 1000)    -- (2) provider's own radius
  AND EXISTS (SELECT 1 FROM provider_services ps
              WHERE ps.provider_id = p.id AND ps.service_id = :serviceId)
  AND EXISTS (SELECT 1 FROM provider_vehicle_compatibility c
              WHERE c.provider_id = p.id AND c.category_id = :categoryId
                AND (c.fuel_type_id IS NULL OR c.fuel_type_id = :fuelTypeId))
  -- emergency mode only (BR-02, DB-A): AND p.accepting_requests
  --                                     AND p.active_jobs < p.max_concurrent_jobs AND <open now>
  -- offer-next only (SD-07):    AND p.id NOT IN (:alreadyTriedProviderIds)
ORDER BY distance_m
LIMIT 50;
```

`:point` = `ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography`. **Longitude comes first.** Condition (1) is written separately on purpose: a radius that is the same for every row lets PostGIS use the index. Condition (2), which differs per provider, then filters the small result. *(Found by testing: combining them into `LEAST(…)` would have prevented the index from being used.)* The 0.55 / 0.30 / 0.15 ranking (BR-01) and "open now" are computed in Java on these ≤ 50 rows.

**Tested with Colombo data** (customer at Colombo Fort, hybrid car, tyre repair, 15 km): Kamal Tyre Centre, Borella **3.7 km** ✅; Sunil Auto Care, Nugegoda **8.8 km** ✅; Kandy Motors **excluded** (95 km) ✅.

---

## 8. Security, privacy, retention and anonymisation (DB-E, DB-G)

### 8.1 Principles
1. **Keep personal data only while there's a clear reason**, then anonymise or delete it.
2. **Protect history from editing**, but don't keep it forever.
3. **Anonymise on account deletion** what other people's records still need. **Erase** everything else.
4. All periods below are **provisional** and will be confirmed against Sri Lanka's Personal Data Protection Act No. 9 of 2022 (and any other relevant law for future markets) in the **M11 legal review**. Changing a period is a configuration change, or one new migration for the protected tables.

### 8.2 Data classification and retention

| Table | Personal data? | Protected (immutable)? | Retention (provisional) | Then |
|---|---|---|---|---|
| `users` | **Yes**: name, email, phone | No | While the account exists | Anonymised on deletion (§8.3) |
| `refresh_tokens`, `password_reset_tokens` | Indirect (hashes) | No | Until expired or used | Deleted after 30 days |
| `device_tokens` | Indirect | No | While valid | Deleted on logout, on account deletion, if FCM rejects it, or after 270 days unseen |
| `vehicles` | **Yes**: registration number, nickname, notes | No | While the account exists | Personal fields erased on deletion. Row soft-deleted |
| `providers` | **Partly**: phone and address (often a person's own), business name for sole traders | No | While the account exists | `CLOSED` + anonymised on deletion. Location rounded to about 1 km |
| `provider_verification_documents` + files | **Yes**: ID and registration documents | No | While the provider is active, + 1 year after `REJECTED`/`CLOSED` | Rows **and files** deleted |
| `assistance_requests` | **Yes**: exact location, free text, vehicle snapshot | No | Exact location and free text: **90 days** after closing | Location rounded to about 1 km. Description, location note, cancel reason and registration number in the snapshot cleared |
| ″ (whole record) | After the 90-day step: none | No | **3 years** after closing | Deleted, together with its attempts and history |
| `assistance_request_attempts` | Reject reason (free text) | No | Free text 90 days; record 3 years | Cleared, then deleted with the request |
| `request_status_history` | **No** (codes and ids only) | **Yes** | 3 years | Deleted with its request (allowed only after retention) |
| `reviews` | Comment may identify the author | No | 3 years after posting | Deleted (rating recount by trigger). Comment erased earlier if the author deletes their account |
| `notifications` | Text may mention names | No | 90 days | Deleted |
| `outbox_messages` | Payload (push text; reset link until sent) | No | Sent: 7 days; failed or expired: 30 days | Deleted. The reset link is cleared from the payload as soon as the message is no longer pending |
| `admin_audit_log` | Admin id, target id, reason (**rule:** no personal data in `details` or `reason`) | **Yes** | **3 years** | Deleted (allowed only after retention) |
| Application logs | No personal data allowed (NFR-PRIV-02) | — | 30 days | Deleted |
| Database backups | Copies of all of the above | — | 30 days, rolling | Overwritten. **Deleted data disappears from backups within 30 days** |

The daily **`RetentionJob`** (architecture §5.4) applies these rules in small batches and writes a summary to the log.

### 8.3 Account deletion: exactly what happens (DB-G)

Deletion is refused while the user has an active request or job (AD-08). Otherwise, **in one transaction**:

| Field | Action |
|---|---|
| `users.full_name` | → `Deleted user` |
| `users.email` | → `deleted+<id>@invalid` (keeps the unique rule working, no longer identifies anyone) |
| `users.phone`, `suspended_reason`, `last_login_at` | **Erased** (NULL) |
| `users.password_hash` | → an unusable value (no login possible) |
| `users.status` / `deleted_at` / `token_version` | `DELETED` / now / +1 |
| All refresh tokens, reset tokens, device tokens, notifications, pending outbox messages | **Deleted** |
| `vehicles`: registration number, nickname, notes | **Erased**; vehicles soft-deleted |
| The user's past requests: description, location note, cancel reason, snapshot registration number | **Erased**; exact location rounded to about 1 km |
| The user's reviews: comment | **Erased**. The star rating stays, anonymous, so provider ratings remain fair |
| **Provider accounts additionally:** business name, phone, address, description | → `Deleted provider` / erased; status `CLOSED`; location rounded; **documents and files deleted** |
| What stays | Anonymous request records (status, times, service, rough area, which provider), attempt outcomes, history codes, star ratings, until their own retention ends (§8.2) |

**Why keep anything at all:** the remaining anonymous records keep *other* people's information correct. A provider's job history and ratings, and the customer side of past jobs, would otherwise silently change. None of it identifies the deleted person. This decision is **revisited in the M11 legal review**.

### 8.4 Other security measures

| Concern | Design |
|---|---|
| Passwords and tokens | Only hashes stored (DB-11). Reset tokens single-use, 30 minutes |
| Session revocation | `refresh_tokens.revoked_at` (immediate) + `users.token_version` (access tokens ≤ 30 s) |
| Exact location | Shown to a provider only after acceptance (BR-10). Rounded after 90 days |
| Verification documents | Only metadata in the database. Files in private storage under random names (NFR-SEC-07) |
| History and audit | Protected from editing; deleted only after retention (DB-E) |
| Database accounts (production, M11) | The app connects with a data-only user (no `DROP`/`ALTER`). Flyway uses a separate migration user |

---

## 9. Validation results

### 9.1 Automated database tests (M2-DB-02, 2026-12-10)

Every M1 database test below now runs **automatically on every `mvnw verify`** as a JUnit test, against the real Flyway migrations (V1, V2, V3) on a temporary `postgis/postgis:17-3.5` database (Testcontainers, ADR-16). The developer's local `autorescue-db` is never used. Final result on the owner's PC: **142 tests, 0 failures, 0 errors, 0 skipped** (whole backend), BUILD SUCCESS.

| M1 tests | Automated in (`backend/src/test/java/com/autorescue/db/rules/`) |
|---|---|
| 1–7, 16, 19 | `RequestAndOfferRulesTest` |
| 8–14, plus **12a** (every document type can be stored) | `AccountVehicleProviderRulesTest` |
| 15, 25, 26 | `OfferRaceAndCountersRulesTest` (test 15 is a real two-session race) |
| 17, 18, 31, 32 | `ProtectedRecordsRulesTest` |
| 20–24 | `ProviderCapacityRulesTest` (test 21 is a real two-session race) |
| 27–30 | `DerivedStatisticsRulesTest` |
| 33–36 | `AnonymisationRulesTest` |
| 37 and the spatial-index check | `NearbySearchRulesTest` (test-only Colombo sample data, `src/test/resources/db/fixtures/colombo-sample.sql`) |
| 38–47, plus **45a** (an acceptance waiting for a suspension is refused) | `SuspensionRulesTest` (tests 45, 45a and 46 are real two-session races) |
| UI-7 checks (§5.7), 9 tests | `EmergencyAndSupportContactsRulesTest` |
| New guard: no CHECK may allow a value longer than its column | `CheckValuesFitTheirColumnsTest` |

**How the tests are made trustworthy** (`db/support/`): each test gets its **own copy** of the migrated database (`TestDatabases`, `IsolatedDatabaseTest`), so tests never affect each other. Every refusal is checked by its **exact constraint name or trigger reason** (`Refusals`), so a test cannot pass because of a typo or a different rule. Race tests ask PostgreSQL itself that the second session is really waiting for a lock (`Concurrency`), with no timing guesses. Self-checks (`DatabaseTestSupportSelfTest`) prove these helpers fail when they should, and a scratch-only mutation (removing the `APPROVED` guard from the capacity trigger) made exactly the two tests that depend on it fail.

**Defect found by the automation:** `provider_verification_documents.doc_type` was `varchar(20)`, too short for the allowed value `BUSINESS_REGISTRATION` (21 characters). Fixed by Flyway **V3** (owner-approved; see §10). No other defect was found.

**What these tests do not cover yet:** steps that the Java application will perform (accepting and timing out offers, suspension handling, account deletion and anonymisation) are written in the tests as SQL that follows the approved patterns (§5.3, §8.3 and `docs/04-request-state-machine.md` §3.2). They prove the **database** guarantees. The **Java implementations** are tested again in their own tasks: M9 request transitions and suspension handling (M9-REQ-06, SM-T01…T40) and account deletion and anonymisation (M11-PRV-01). Running these tests in CI is confirmed in M2-OPS-01.

### 9.2 Original M1 validation (manual, 2026-12-09)

The complete schema (`docs/03-database-schema-draft.sql`) was created in an empty PostgreSQL 16 + PostGIS 3.4 database: **24 tables, 1 view, 4 trigger functions, no errors**. Colombo sample data was loaded, and then each test **deliberately tried to break a rule**:

| # | Attempt | Result |
|---|---|---|
| 1 | Second active request for the same customer | ✅ refused (`ux_requests_one_active_per_customer`) |
| 2 | Same idempotency key twice | ✅ refused |
| 3 | Second **open** offer on the same request | ✅ refused (`ux_attempts_one_open_offer`) |
| 4 | Same provider offered the same request twice | ✅ refused |
| 5 | Request marked ACCEPTED without an assigned provider | ✅ refused |
| 6 | Request closed without `closed_at` | ✅ refused |
| 7 | Offer deadline before offer time | ✅ refused |
| 8 | Duplicate "all fuel types" compatibility row | ✅ refused (`NULLS NOT DISTINCT`) |
| 9 | Rating 6 | ✅ refused |
| 10 | Same email in different letter case | ✅ refused (`citext`) |
| 11 | Registration without 18+ confirmation | ✅ refused |
| 12 | 6 MB document | ✅ refused |
| 13 | Second provider profile for one account | ✅ refused |
| 14 | Vehicle with no model information | ✅ refused |
| 15 | **Race:** provider accepts, then a late timeout runs | ✅ accept updated 1 row, timeout updated **0** |
| 16 | Second ACCEPTED attempt on the same request (conflicting assignment) | ✅ refused (`ux_attempts_one_accepted`) |
| 17 | Editing a history row | ✅ refused (trigger) |
| 18 | Editing, or deleting a recent, audit row | ✅ refused (trigger) |
| 19 | SYSTEM history entry with a user id | ✅ refused |
| — | Nearby search uses the spatial index | ✅ `Index Scan using ix_providers_location_approved` |

**Added for v1.0 (your conditions):**

| # | Test | Result |
|---|---|---|
| 20 | **DB-A:** accept a 2nd job for a capacity-1 provider | ✅ refused (`ck_providers_capacity`) |
| 21 | **DB-A, real race:** two separate database sessions accept jobs for the same capacity-1 provider at the same moment | ✅ first committed; second **waited, then was refused**; `active_jobs` stayed at 1 |
| 22 | DB-A: a provider with capacity 2 takes a second job | ✅ allowed, `active_jobs = 2` |
| 23 | DB-A: lower capacity below current active jobs | ✅ refused |
| 24 | DB-A: completing a job frees capacity | ✅ `active_jobs` 1 → 0 |
| 25 | **DB-D:** reject an offer, then retry the same reject | ✅ counted **once** |
| 26 | DB-D: a timeout inside a transaction that is rolled back | ✅ counted **zero** times |
| 27 | DB-D: rating after a 4-star review, then after the admin hides it | ✅ 4.00 (1) → 0.00 (0), recomputed from reviews |
| 28 | DB-D: reconciliation on clean data | ✅ 0 mismatches |
| 29 | DB-D: deliberately corrupt a counter | ✅ **detected** (1 mismatch) |
| 30 | DB-D: reconciliation correction | ✅ back to 0 mismatches |
| 31 | **DB-E:** delete an audit row older than retention | ✅ allowed |
| 32 | DB-E: delete a recent history row | ✅ refused |
| 33 | **DB-G:** anonymise a customer (name, email, phone erased) | ✅ accepted by all constraints |
| 34 | DB-G: close and anonymise a provider | ✅ accepted |
| 35 | DB-G: an **active** user without a phone | ✅ refused |
| 36 | DB-G: an **approved** provider without a phone | ✅ refused |
| 37 | Documented search query (§7) with Colombo data | ✅ Borella 3.7 km, Nugegoda 8.8 km, Kandy excluded |

**Added for v1.1 (SM-1):** tests 38–47 (provider suspension across offer, ACCEPTED and ON_THE_WAY in one transaction; suspended provider can't accept; one replacement only; intervention consistency; support reassignment; admin history needs the admin id; customer suspension; **suspension-versus-acceptance race in both orders**; statistics still reconcile). Details in `docs/04-request-state-machine.md` §9.2. All 37 earlier tests were re-run on the v1.1 schema and pass.

These tests are now automated: see §9.1.

---

## 10. Migration plan (Flyway)

Decided at M2-DB-01 (decision A1, 2026-12-09). The earlier plan of seven migrations, one per milestone, was replaced: the whole approved design already exists, so it is created in one step and tested as a whole.

| Migration | Contents | Status |
|---|---|---|
| `V1__baseline_schema.sql` | The complete structure of `03-database-schema-draft.sql` v1.2, unchanged: extensions `postgis` and `citext`, all **26 tables** (including `emergency_contacts` and `support_contacts`), constraints, 26 indexes, 6 functions, 7 triggers, 1 view | ✅ M2-DB-01 |
| `V2__seed_lk_emergency_contacts.sql` | The draft's INSERT, unchanged: Sri Lanka Police 119, Ambulance (Suwa Seriya) 1990, Fire and rescue 110. **No support contacts** (UI-5: the owner provides them before launch) | ✅ M2-DB-01 |
| `V3__widen_document_type_column.sql` | `provider_verification_documents.doc_type` from `varchar(20)` to `varchar(30)`: the allowed value `BUSINESS_REGISTRATION` is 21 characters (defect found by the M2-DB-02 tests). Its CHECK is re-created with the same definition, because a type change rewrites the stored form; the result equals the draft line for line. Values unchanged | ✅ M2-DB-02 |
| `V4__…` and later | Every later change to the database, as a new file | when needed |

Files: `backend/src/main/resources/db/migration/`. Flyway applies them when the backend starts and records each one in `flyway_schema_history`.

**How they are tested (every `mvnw verify`; Docker Desktop must be running).** Testcontainers starts brand-new temporary `postgis/postgis:17-3.5` databases and removes them afterwards; the developer's `autorescue-db` is never used by tests.
- `FlywayMigrationTest` starts the application on a temporary database: every migration (V1, V2, V3) applied successfully, exactly the 26 approved tables, the GiST index on `providers.location` (`geography(Point,4326)`), exactly the three LK numbers, no support contacts, and proof that the connection is the temporary database.
- `SchemaMatchesApprovedDraftTest` builds one database with Flyway (all migrations) and another by running the draft file itself, and compares complete catalogue snapshots (`SchemaSnapshot`): tables, views, sequences, columns with exact types, NOT NULL, defaults, identity and generated columns, every PRIMARY KEY, FOREIGN KEY (with ON DELETE and deferrable), CHECK and UNIQUE constraint, every index definition, function source, trigger definition, view query, and the seeded rows. Result: **0 differences**. A self-check plants a new column and drops an index, and both must be reported.

**Rules.** A migration is **never edited after being applied** to any database; corrections are new migrations. The draft is kept equal to the result of all migrations: a migration that changes the structure updates the draft in the same task, so the comparison test keeps checking everything. The first migration of the developer's local database happened in M2-BE-05 (2026-12-10, owner-approved): after a read-only check (only PostGIS objects, no Flyway history) and a verified `pg_dump` backup outside the repository, the backend started in the `dev` profile and Flyway applied V1, V2 and V3 to `autorescue-db` (all successful, now at version 3). From now on the local database is updated by Flyway whenever the backend starts in `dev`.

---

## 11. Consistency check

| Approved item | Covered by | ✅ |
|---|---|---|
| One provider at a time, 2 min / 15 min / max 5 (D1, BR-03) | Attempts table, partial indexes, snapshot columns, §6 | ✅ |
| REJECTED vs EXPIRED, full attempt history (D8, BR-04/05) | `status`, `close_reason`, attempts kept forever | ✅ |
| Radius service area (D5) + PostGIS search | `service_radius_km`, §7 | ✅ |
| One role per account (D4) | `users.role`, `providers.owner_user_id` unique | ✅ |
| Public discovery (Q2) | Search reads only APPROVED providers | ✅ |
| Password reset, token version, terms acceptance (architecture §8) | `password_reset_tokens`, `users.token_version`, `terms_*`, `age_confirmed` | ✅ |
| Transactional outbox (ADR-07, SD-09) | `outbox_messages` | ✅ |
| Reuse detection, immediate refresh revocation (SD-01, §5.9) | `refresh_tokens.family_id/used_at/revoked_at` | ✅ |
| Atomic transitions, no duplicate assignment (condition 3) | §5.1, §5.3, tests 1–5, 15, 16 | ✅ |
| Cancel only before arrival (FR-ASSIST-11) | Enforced by the transition table (application); `cancel_reason` stored | ✅ |
| Audit (FR-ADMIN-06) | `admin_audit_log`, protected | ✅ |
| DB-A capacity, race-safe | §5.4, tests 20–24 | ✅ |
| DB-D derived vs authoritative, no double counting, reconciliation | §5.5, tests 25–30 | ✅ |
| DB-E / DB-G retention, classification, anonymisation | §8, tests 31–36 | ✅ |
| SM-1 suspension, replacement, interventions, race-safe | §5.6, tests 38–47 | ✅ |
| Retention (SRS 6.2, provisional; updated to match §8.2 in SRS v1.0.2) | §8.2, `RetentionJob` | ✅ |

**Conflicts found:** none. **Improvement found by testing:** the index-friendly radius condition (§7).

---

## 12. Decisions (resolved 2026-12-09)

| # | Decision | Outcome | Where |
|---|---|---|---|
| DB-A | Several active jobs per provider | **Approved with conditions:** configurable capacity (default 1, range 1–20), never exceeded, race-safe, availability switch kept | §5.4, tests 20–24 |
| DB-B | One opening-hours range per day; overnight ranges supported | **Approved.** Split hours are a future enhancement (BACKLOG) | §3.2 (`provider_operating_hours`) |
| DB-C | Timeout settings snapshotted per request | **Approved** | §6 |
| DB-D | Running totals on providers | **Approved with conditions:** originals are the source of truth, trigger-maintained, no double counting, nightly reconciliation, derived vs authoritative documented | §5.5, tests 25–30 |
| DB-E | Immutable history and audit | **Approved with modification:** protected from editing, deletable after retention, classification and retention policy defined | §8.1–8.2, tests 31–32 |
| DB-F | Checked text status values | **Approved:** database `CHECK`s + backend transition validation | DB-13 |
| DB-G | Anonymise on account deletion | **Approved with conditions:** exact field list, minimum retained data, revisit in M11 legal review | §8.3, tests 33–36 |

**One new API error code came out of DB-A:** `PROVIDER_AT_CAPACITY` (409). It will be included in the API specification together with the seven approved earlier.
