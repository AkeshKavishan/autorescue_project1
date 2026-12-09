# AutoRescue — Database Design

| | |
|---|---|
| **Document** | `docs/03-database.md` (+ `docs/03-database-schema-draft.sql`) |
| **Version** | 0.1, **draft for review** |
| **Date** | 2026-12-09 |
| **Consistent with** | SRS v1.0.1 · use cases v1.0 · activity diagrams v1.0 · sequence diagrams v1.0 · architecture v1.0 |
| **Validated** | The full schema was created on PostgreSQL 16 + PostGIS 3.4 with Colombo sample data, and **19 integrity tests passed** (§9). The target is PostgreSQL 17 + PostGIS 3.5, and every feature used exists in both |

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
| DB-09 | **Counters on `providers`** (rating average and count, offers accepted, rejected, timed out), updated in the same transaction as the event | Ranking reads 5 numbers instead of counting thousands of history rows per search | Fast ranking (BR-01, NFR-PERF-01) |
| DB-10 | **Append-only history and audit:** triggers forbid editing `request_status_history` and editing or deleting `admin_audit_log` | Once written, history can't be changed, even by a bug | Trustworthy audit (FR-ADMIN-06, BR-12) |
| DB-11 | **Secrets stored only as hashes** (refresh tokens, reset tokens, passwords) | The database stores a fingerprint, never the token itself. A stolen database copy can't be used to log in | NFR-SEC-02/03, FR-AUTH-08 |
| DB-12 | **Nothing extra:** no separate customers table, no enum types, no triggers except the append-only ones, no stored procedures for business logic | Business rules live in Java (ADR-06). The database protects invariants | Keeps the database simple for one developer |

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
    varchar phone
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
    varchar phone
    varchar address_line
    varchar city
    varchar district
    geography location "Point 4326, GiST index"
    numeric service_radius_km "0 < r <= 100"
    boolean offers_roadside
    boolean accepting_requests
    varchar verification_status "DRAFT | PENDING | APPROVED | REJECTED | SUSPENDED"
    varchar rejection_reason
    timestamptz submitted_at
    timestamptz verified_at
    uuid verified_by FK "admin"
    varchar time_zone "Asia/Colombo"
    numeric rating_avg
    int rating_count
    int offers_accepted
    int offers_rejected
    int offers_timed_out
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
    varchar close_reason "NO_ELIGIBLE_PROVIDER | MAX_ATTEMPTS | ..."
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
    varchar withdraw_reason "REQUEST_CANCELLED | REQUEST_EXPIRED | PROVIDER_SUSPENDED"
  }
  request_status_history {
    bigint id PK
    uuid request_id FK
    varchar from_status
    varchar to_status
    varchar actor_type "CUSTOMER | PROVIDER | SYSTEM | ADMIN"
    uuid actor_user_id FK "NULL for SYSTEM"
    varchar reason
    timestamptz created_at "append-only"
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
    timestamptz created_at "append-only"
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
| 13 | `providers` | provider | 🟢 | Business profile + location + counters | Never deleted; hidden by status |
| 14 | `provider_services` | provider | 🟢 | Services offered | Cascade |
| 15 | `provider_vehicle_compatibility` | provider | 🟢 | Supported category + fuel pairs | Cascade |
| 16 | `provider_operating_hours` | provider | 🟢 | Weekly hours | Cascade |
| 17 | `provider_verification_documents` | provider | 🟢 | Document metadata (files in private storage) | Cascade; retention job deletes |
| 18 | `assistance_requests` | assistance | 🔵 | One breakdown request | **Restrict**: history is kept |
| 19 | `assistance_request_attempts` | assistance | 🔵 | Each offer to one provider | Restrict |
| 20 | `request_status_history` | assistance | 🔵 | Every request status change | Append-only |
| 21 | `reviews` | review | 🔵 | One rating per completed request | Restrict |
| 22 | `notifications` | notification | 🔵 | In-app inbox | Cascade; 90-day retention |
| 23 | `outbox_messages` | notification | 🔵 | Reliable push and email delivery | Purged after sending |
| 24 | `admin_audit_log` | admin | 🟢 | Admin actions | **Append-only, never deleted** |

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
| History and audit can't be altered | Triggers `forbid_update` / `forbid_delete` | BR-12, FR-ADMIN-06 |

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
  -- emergency mode only (BR-02): AND p.accepting_requests AND <open now>
  -- offer-next only (SD-07):    AND p.id NOT IN (:alreadyTriedProviderIds)
ORDER BY distance_m
LIMIT 50;
```

`:point` = `ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography`. **Longitude comes first.** Condition (1) is written separately on purpose: a radius that is the same for every row lets PostGIS use the index. Condition (2), which differs per provider, then filters the small result. *(Found by testing: combining them into `LEAST(…)` would have prevented the index from being used.)* The 0.55 / 0.30 / 0.15 ranking (BR-01) and "open now" are computed in Java on these ≤ 50 rows.

**Tested with Colombo data** (customer at Colombo Fort, hybrid car, tyre repair, 15 km): Kamal Tyre Centre, Borella **3.7 km** ✅; Sunil Auto Care, Nugegoda **8.8 km** ✅; Kandy Motors **excluded** (95 km) ✅.

---

## 8. Security, privacy and audit in the data

| Concern | Design |
|---|---|
| Passwords and tokens | Only hashes stored (DB-11). Reset tokens are single-use with `used_at`, and expire after 30 min |
| Session revocation | `refresh_tokens.revoked_at` (immediate) + `users.token_version` (access tokens ≤ 30 s) |
| Exact location privacy | Stored on the request, but the API returns it to the provider only after acceptance (BR-10). The retention job rounds coordinates to about 1 km after 90 days (SRS 6.2, provisional) |
| Password-reset emails in the outbox | The payload holds the reset link only until it's sent. The dispatcher **clears the link from the payload** when the message becomes `SENT`, `FAILED` or `EXPIRED`, and `expires_at` stops sending after the link's 30-minute life |
| Account deletion | `users` row anonymised (name → "Deleted user", email → `deleted+<id>@invalid`, phone cleared), status `DELETED`, all tokens revoked. Requests and reviews kept, without identity |
| Verification documents | Only metadata in the database. Files in private storage under random `storage_key` names (NFR-SEC-07) |
| Audit | `admin_audit_log` append-only. `request_status_history` can't be edited |
| Database account (production, M11) | The app connects with a user that has data rights only (no `DROP`/`ALTER`). Flyway uses a separate migration user |

---

## 9. Validation results

The complete schema (`docs/03-database-schema-draft.sql`) was created in an empty PostgreSQL 16 + PostGIS 3.4 database: **24 tables, no errors**. Colombo sample data was loaded, and then each test **deliberately tried to break a rule**:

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
| 18 | Editing or deleting an audit row | ✅ refused (trigger) |
| 19 | SYSTEM history entry with a user id | ✅ refused |
| — | Nearby search uses the spatial index | ✅ `Index Scan using ix_providers_location_approved` |

These tests become automated **Testcontainers** tests (with the real `postgis/postgis:17-3.5` image) in M2–M9 (ADR-16).

---

## 10. Migration plan (Flyway, built milestone by milestone)

| Migration | Contents | Milestone |
|---|---|---|
| `V1__extensions.sql` | `postgis`, `citext` | M2 |
| `V2__identity.sql` | users, refresh_tokens | M3 |
| `V3__catalog_vehicles.sql` | catalogue tables, vehicles + seed data (categories, fuel types, common Sri Lankan brands/models, services) | M4 |
| `V4__providers.sql` | providers and the four provider tables, GiST index | M5 |
| `V5__audit.sql` | admin_audit_log + append-only triggers | M7 |
| `V6__assistance.sql` | problem types, requests, attempts, history | M9 |
| `V7__notifications_reviews_reset.sql` | device_tokens, notifications, outbox_messages, reviews, password_reset_tokens | M10 |

Each migration is tested by Testcontainers before it's committed. Migrations are **never edited after being applied**; changes are new migrations.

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
| Audit (FR-ADMIN-06) | `admin_audit_log`, append-only | ✅ |
| Retention (SRS 6.2, provisional) | Timestamps on every table; `RetentionJob` (architecture §5.4) | ✅ |

**Conflicts found:** none. **Improvement found by testing:** the index-friendly radius condition (§7).

---

## 12. Decisions needing your approval before step 7 (API specification)

| # | Question | My recommendation |
|---|---|---|
| **DB-A** | Can a provider have **several active jobs at once** (for example a towing company with three trucks)? | **Yes, no limit.** Providers switch "accepting requests" off when busy. A limit can be added later |
| **DB-B** | Operating hours: **one time range per day** (no lunch-break splits in the MVP); overnight hours such as 20:00–02:00 are supported. | **Accept.** Split shifts are a future enhancement |
| **DB-C** | Store the **timeout settings on each request** (snapshot), so changing the configuration never affects requests in progress. | **Accept** |
| **DB-D** | Keep **counters** (ratings, offers accepted, rejected, timed out) on the provider row for fast ranking. | **Accept** |
| **DB-E** | History and audit tables are **append-only** (database triggers): rows can never be edited, and audit rows never deleted. After 2 years, the retention job **anonymises** old requests (clears description, rounds location) but keeps their history. | **Accept** |
| **DB-F** | Statuses stored as **text + CHECK list** instead of PostgreSQL enum types. | **Accept** |
| **DB-G** | Deleted accounts are **anonymised, not erased**, so other users' request and review history stays consistent (FR-USER-04). | **Accept**, to be confirmed in the M11 legal review |
