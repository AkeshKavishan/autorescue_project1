# AutoRescue API — Guide

| | |
|---|---|
| **Specification** | [`openapi.yaml`](openapi.yaml), OpenAPI 3.1 |
| **Version** | **1.2, approved** 2026-12-09 (API-1…API-7; 1.1 SM-1 fields; 1.2 contact endpoints) |
| **Date** | 2026-12-09 |
| **Consistent with** | SRS v1.0.5 · state machines v1.0 · use cases v1.0 · activity diagrams v1.0 · sequence diagrams v1.1 · architecture v1.1 · database v1.0 |
| **Validated** | `redocly lint`: **valid, 0 errors, 0 warnings**. Automated checks: every operation has roles and SRS links, every protected operation declares 401/403, and all 74 MVP requirements are covered (§6) |

> **What is an API specification?** The API is the set of "doors" the mobile app uses to talk to the backend: each door is a URL plus a method (GET = read, POST = create or act, PUT = replace, PATCH = change part, DELETE = remove). The specification describes **exactly** what each door accepts and returns, including every error. It's written in the **OpenAPI** standard, so tools can check it automatically, show it as an interactive page (Swagger UI, from M2), and later check that the Java code matches it. The Flutter app (M8) is built against this contract.

---

## 1. Conventions (the same for every endpoint)

| Topic | Rule |
|---|---|
| Base URL | `/api/v1` on whichever host serves the API (local: `http://localhost:8080/api/v1`) |
| Format | JSON in and out. File upload uses `multipart/form-data` |
| Login | `Authorization: Bearer <accessToken>` (valid ~15 min). When it expires the API answers `401 TOKEN_EXPIRED`, and the app calls `/auth/refresh` and retries **once** |
| Public endpoints | Catalogue lists, provider search and provider pages work **without login** (SRS Q2) and are rate-limited |
| Ids | UUIDs for users, vehicles, providers and requests; small numbers for catalogue items |
| Times | UTC ISO-8601, e.g. `2026-12-09T05:30:00Z`. The app shows Sri Lankan time |
| Locations | `{ "lat": 6.9344, "lng": 79.85 }` |
| Lists | `?page=0&size=20` (max 100) → `{ "items": [...], "page", "size", "totalItems" }` |
| Duplicate protection | `POST /assistance-requests` needs an `Idempotency-Key` header (a UUID). Sending it again returns the same request |
| Concurrent edits | Job status updates send the `version` the app last saw. If someone changed it first, the answer is `409 STALE_VERSION` and the app reloads |
| Rate limits | `429 RATE_LIMITED` with a `Retry-After` header (seconds). Limits are in architecture §5.8 |
| Not yours | Something that exists but isn't yours returns `404`, never `403`, so nobody can probe which ids exist |

## 2. Errors

Every error has the same shape (RFC 9457 "Problem Details" + a stable `code`):

```json
{
  "type": "https://autorescue.app/problems/offer-no-longer-available",
  "title": "This request is no longer available",
  "status": 409,
  "code": "OFFER_NO_LONGER_AVAILABLE",
  "detail": "The offer timed out at 05:32:00 UTC.",
  "instance": "/api/v1/assistance-requests/e5d2…/accept",
  "traceId": "4f1c2a9e7b"
}
```

The app decides what to do from **`code`**, never from the message text, which can change or be translated.

| Code | HTTP | Meaning and typical cause | What the app does |
|---|---|---|---|
| `VALIDATION_ERROR` | 400 | A field is invalid (`errors[]` lists which) | Highlight the fields |
| `MALFORMED_REQUEST` | 400 | Broken JSON or a wrong type | Bug: log it |
| `UNAUTHENTICATED` | 401 | No token sent | Go to login |
| `INVALID_CREDENTIALS` | 401 | Wrong email or password (same message for both) | "Email or password is incorrect" |
| **`TOKEN_EXPIRED`** ★ | 401 | Access token expired | Refresh silently, retry once |
| `TOKEN_INVALID` | 401 | Token damaged or forged | Go to login |
| **`SESSION_REVOKED`** ★ | 401 | Session ended: reused refresh token, password change, suspension or deletion | Clear tokens, go to login |
| **`ACCOUNT_DISABLED`** ★ | 403 | Account suspended or deleted | Explain and offer support contact |
| `FORBIDDEN` | 403 | Wrong role (e.g. a customer calling a provider endpoint) | Bug: log it |
| `NOT_FOUND` | 404 | Doesn't exist, or isn't visible to you | "Not found" |
| `RATE_LIMITED` | 429 | Too many requests | Wait `Retry-After` seconds |
| `EMAIL_ALREADY_REGISTERED` | 409 | Email in use | Offer "Log in" or "Forgot password" |
| **`RESET_TOKEN_INVALID`** ★ | 400 | Reset link missing, used or expired | Offer to request a new link |
| `ACTIVE_JOBS_EXIST` | 409 | Can't delete the account during an active request or job (AD-08) | Explain |
| `VEHICLE_IN_ACTIVE_REQUEST` | 409 | Can't delete a vehicle used by an active request | Explain |
| `PROVIDER_PROFILE_EXISTS` | 409 | A business profile already exists for this account | Open the existing one |
| `PROFILE_INCOMPLETE` | 422 | Submitted for review with mandatory information missing. `errors[]` names each missing item (services, vehicles, hours, documents, contact details, location…) | Show each item with a link to fix it |
| `CAPACITY_BELOW_ACTIVE_JOBS` | 409 | Capacity can't be set below the current number of active jobs (DB-A) | Explain |
| `FILE_TOO_LARGE` / `UNSUPPORTED_FILE_TYPE` | 400 | Document over 5 MB, or not PDF/JPG/PNG | Explain |
| `ACTIVE_REQUEST_EXISTS` | 409 | The customer already has an active request (`activeRequestId` included) | Open that request |
| `PROVIDER_NOT_ELIGIBLE` | 422 | The chosen provider doesn't match the vehicle, service or location | Refresh the list |
| `PROVIDER_NOT_ACCEPTING` | 422 | The chosen provider switched off or is closed now | Refresh the list |
| **`PROVIDER_AT_CAPACITY`** ★ | 409 / 422 | Provider is full: 422 when the customer picks them, 409 when the provider tries to accept (the offer then moves on automatically) | Customer: pick another. Provider: "You're at full capacity" |
| **`OFFER_NO_LONGER_AVAILABLE`** ★ | 409 | Offer timed out, was withdrawn, or isn't yours | "This request is no longer available" |
| **`ILLEGAL_TRANSITION`** ★ | 409 | Status change not allowed (e.g. ACCEPTED → COMPLETED) | Bug or stale screen: reload |
| `STALE_VERSION` | 409 | The `version` sent is older than the stored one: another device or the system changed the job first. The body includes `currentStatus` and `currentVersion` | Reload the job, show the new status, offer the action again **only if still valid**. Never retry blindly |
| **`CANCEL_NOT_ALLOWED`** ★ | 409 | Provider has arrived, or the request is already closed | "Please contact support" |
| `ALREADY_REVIEWED` | 409 | This request was already reviewed | Show the existing review |
| `REVIEW_NOT_ALLOWED` | 422 | Request not completed (or not yours) | Hide the review button |
| `INTERNAL_ERROR` | 500 | Unexpected server error (`traceId` for support) | "Something went wrong" + retry |

★ = the eight codes you approved: the seven from the sequence diagrams, plus `PROVIDER_AT_CAPACITY` from database decision DB-A.

**How the codes are counted:** the specification defines **31 codes**: the **8 approved ★ codes** + **23 supporting codes**. The supporting codes are the standard refusals every endpoint needs (validation, login, not found, rate limit), plus specific business refusals (profile, files, capacity setting, reviews, stale version). Each one is listed above with its HTTP status, meaning and expected app behaviour, and every code mentioned in a response is defined (checked automatically). All errors use the **same format**, the RFC 9457 body above.

## 3. Endpoint index

**Roles:** P = public (no login), C = CUSTOMER, Pr = PROVIDER, Any = any logged-in user. **Release:** A = MVP-A, B = MVP-B.

| Method | Path | Role | Rel. | Purpose | Requirements |
|---|---|---|---|---|---|
| POST | `/auth/register` | P | A | Register (18+ and terms required) | FR-AUTH-01…03, 06, 10 |
| POST | `/auth/login` | P | A | Log in (admins refused) | FR-AUTH-04, 07 |
| POST | `/auth/refresh` | P | A | Rotate tokens, with reuse detection | NFR-SEC-03, SD-01 |
| POST | `/auth/logout` | Any | A | End this device's session | FR-AUTH-05 |
| POST | `/auth/password-reset/request` | P | B | Email a reset link (always `202`) | FR-AUTH-08 |
| POST | `/auth/password-reset/confirm` | P | B | Set a new password; ends all sessions | FR-AUTH-08 |
| GET / PUT | `/users/me` | Any | A | View / edit profile | FR-USER-01 |
| POST | `/users/me/password` | Any | A | **New:** change password (current password required); other sessions end; security notification | FR-USER-02, FR-AUTH-12 |
| DELETE | `/users/me` | Any | B | Delete account (password confirm) | FR-USER-03, 04 |
| GET | `/vehicle-categories`, `/fuel-types`, `/services` | P | A | Catalogue | FR-CAT-01 |
| GET | `/problem-types` | P | B | Problems + the services that solve them | FR-CAT-03 |
| GET | `/vehicle-brands`, `/vehicle-brands/{id}/models` | P | A | Brand and model pickers | FR-VEH-05 |
| GET / POST | `/vehicles` | C | A | List / add vehicles | FR-VEH-01, 02 |
| GET / PUT / DELETE | `/vehicles/{id}` | C | A | Manage one vehicle | FR-VEH-03, 04 |
| GET | `/providers/nearby` | P | A | Search (+ `emergency=true` mode) | FR-DISC-01…10, BR-01, 02 |
| GET | `/providers/{id}` | P | A | Provider page | FR-DISC-07 |
| GET | `/providers/{id}/services` | P | A | Provider's services | FR-DISC-07 |
| GET | `/providers/{id}/reviews` | P | B | Provider's reviews | FR-REV-02 |
| POST | `/providers` | Pr | A | Create business profile (DRAFT) | FR-PROV-01 |
| GET / PUT | `/providers/me` | Pr | A | View / edit (also while pending) | FR-PROV-07, 10 |
| PUT | `/providers/me/services` | Pr | A | Services offered | FR-PROV-02 |
| PUT | `/providers/me/vehicle-compatibility` | Pr | A | Supported vehicles | FR-PROV-03 |
| PUT | `/providers/me/operating-hours` | Pr | A | Weekly hours (overnight allowed) | FR-PROV-04, DB-B |
| PATCH | `/providers/me/availability` | Pr | A | On/off switch + job capacity | FR-PROV-05, 11 |
| GET / POST | `/providers/me/documents` | Pr | A | Verification documents | FR-PROV-06 |
| POST | `/providers/me/submit` | Pr | A | **New:** submit for admin review | AD-04 |
| POST | `/assistance-requests` | C | B | Create request (Idempotency-Key) | FR-ASSIST-01…03, 12, 13 |
| GET | `/assistance-requests/my` | C | B | My request history | FR-ASSIST-15 |
| GET | `/assistance-requests/{id}` | C / Pr | B | Details (what you see depends on who you are) | FR-ASSIST-05, 08, 10 |
| GET | `/assistance-requests/{id}/timeline` | C / Pr | B | Status history + attempts | BR-12 |
| POST | `/assistance-requests/{id}/cancel` | C / Pr | B | Cancel (only before the provider arrives) | FR-ASSIST-11 |
| GET | `/providers/me/offers` | Pr | B | Open offers with countdown | FR-ASSIST-04 |
| GET | `/providers/me/jobs` | Pr | B | Job history | FR-ASSIST-15 |
| POST | `/assistance-requests/{id}/accept` | Pr | B | Accept (atomic, capacity-checked) | BR-08, BR-14 |
| POST | `/assistance-requests/{id}/reject` | Pr | B | Reject; moves to the next provider | FR-ASSIST-06, 07 |
| PATCH | `/assistance-requests/{id}/status` | Pr | B | On the way / arrived / in progress / completed | FR-ASSIST-09 |
| POST | `/reviews` | C | B | Rate a completed job once | FR-REV-01 |
| POST | `/devices` · DELETE `/devices/{deviceId}` | Any | B | Register / remove a phone for push | FR-NOTIF-03 |
| GET | `/notifications` · PATCH `/notifications/{id}/read` | Any | B | In-app notifications | FR-NOTIF-02 |

**Admin website (not part of this API):** server-rendered pages under `/admin/**` (architecture §5.9): login, verification queue and decisions, document viewing, user and provider suspension, catalogue management, request monitor, review moderation, statistics and reconciliation (UC-30…36). They're specified with the screen designs in step 9.

## 4. Key flows in API calls

**Customer, emergency (SD-05 → SD-08):**
```
GET  /providers/nearby?lat=…&lng=…&vehicleId=…&serviceId=…&emergency=true
POST /assistance-requests            (Idempotency-Key: <uuid>)   → 201 PENDING, currentAttempt.expiresAt
GET  /assistance-requests/{id}       every ~10 s                  → status changes, provider phone after ACCEPTED
POST /reviews                        after COMPLETED
```
**Provider (SD-06):**
```
push "New request" → GET /providers/me/offers → POST /assistance-requests/{id}/accept → JobView with exact location
PATCH /assistance-requests/{id}/status {ON_THE_WAY, version} … {COMPLETED, version}
```

## 5. What each role can see (privacy, BR-10)

| Data | Customer (owner) | Provider with an open offer | Assigned provider | Other providers / visitors |
|---|---|---|---|---|
| Vehicle, problem, description | ✅ | ✅ | ✅ | ❌ (`404`) |
| Distance and general area | ✅ | ✅ | ✅ | ❌ |
| **Exact location, customer name and phone** | ✅ | ❌ | ✅ | ❌ |
| Provider name and phone | ✅ after acceptance | — | — | (public profile only) |
| Names of providers who declined | ❌ | ❌ | ❌ | ❌ (admins only) |

## 6. Verification results (2026-12-09)

**Endpoint count, explained:**

| Measure | Number | Explanation |
|---|---|---|
| URL paths in the plan (v0.4) | **40** | |
| URL paths in the specification | **43** | 40 from the plan **+ 3 new** (API-1 `/users/me/password`, API-2 `/providers/me/submit`, API-3 `/devices/{deviceId}`) |
| Operations (method + path) | **50** | Some paths have several methods, e.g. `/users/me` has GET, PUT and DELETE |

*The "46 endpoints" figure in my review message on 2026-12-09 was a counting mistake. These are the correct numbers, all checked by script.*

**Requirement coverage:** every operation lists its SRS requirements (`x-srs`). Of the **74 MVP requirements** (A and B), **61 are implemented by API operations** and **13 are handled outside the API** by design:

| Requirement | Where it's handled |
|---|---|
| FR-ADMIN-01…07, FR-REV-03 | Admin website (`/admin/**`, architecture §5.9) |
| FR-CAT-02 | Catalogue data managed by admins in the admin website |
| FR-CAT-04 | Database rule: deactivate, never delete |
| FR-ASSIST-14 | App screens, driven by `closeReason` in the request |
| FR-ASSIST-16 | App content (safety screen) |
| FR-NOTIF-01 | Server-side outbox dispatcher (SD-09); results visible through `GET /notifications` |

Later requirements (FR-AUTH-09, FR-PROV-09, FR-REV-04) intentionally have no endpoint. **Uncovered: none.**

**Permissions:** every operation lists its allowed roles (`x-roles`). Automated checks confirmed:
- public operations (and only those) need no login;
- every protected operation declares `401`;
- every operation limited to one role declares `403`. **17 operations were missing their `403` declaration in v0.1; all have been added.**

On the server, each operation will also check **ownership** (your vehicle, your offer, your job), and anything not yours returns `404`. **ADMIN** accounts can't use this API at all (refused at login); admin actions exist only in the admin website.

## 7. Consistency check

| Approved item | In the specification | ✅ |
|---|---|---|
| Seven approved error codes + `PROVIDER_AT_CAPACITY` | `ErrorCode` enum, used in the matching responses | ✅ |
| Public, rate-limited discovery (Q2) | `security: [{}]` + `429` on public endpoints | ✅ |
| Strict auth rate limits (architecture §5.8) | `429` on every auth endpoint | ✅ |
| Admins can't get mobile tokens (§5.9) | `/auth/login` description | ✅ |
| Reuse detection, immediate revocation (SD-01, §5.9) | `/auth/refresh`, `SESSION_REVOKED` | ✅ |
| Password change ends other sessions (§5.9) | `/users/me/password` | ✅ |
| One active request, idempotency (BR-09, FR-ASSIST-13) | `Idempotency-Key`, `ACTIVE_REQUEST_EXISTS` | ✅ |
| Capacity never exceeded (DB-A, BR-14) | `PATCH availability`, `accept` → `PROVIDER_AT_CAPACITY` | ✅ |
| 2-minute / 15-minute timers (BR-03) | `currentAttempt.expiresAt`, `expiresAt`, `offerExpiresAt` | ✅ |
| Exact location only after accept (BR-10) | `OfferView` vs `JobView` (§5) | ✅ |
| Cancel only before arrival (FR-ASSIST-11) | `/cancel` → `CANCEL_NOT_ALLOWED` | ✅ |
| Atomic transitions + optimistic locking (condition 3) | `/accept` 409s, `version` on status updates | ✅ |
| No ETA (FR-DISC-09) | `distanceKm` labelled "not an ETA" | ✅ |
| Overnight hours (DB-B) | `operating-hours` description | ✅ |
| Polling + push (ADR-09) | `GET /assistance-requests/{id}` description, `Notification.id` for duplicate detection | ✅ |
| Database v1.0: statuses, close reasons, withdraw reasons, capacity limits, field lengths | Same value lists and limits in the schemas | ✅ |
| Password change ends other sessions, notification (§5.9, FR-AUTH-12) | `/users/me/password`, `PASSWORD_CHANGED` notification type | ✅ |
| Reviews first name only (FR-REV-05) | `PublicReview.authorFirstName` | ✅ |
| All 40 endpoints from plan v0.4 | Present | ✅ |

## 7b. Version 1.1 additions (SM-1, 2026-12-09)

- `closeReason` gains `CANCELLED_BY_ADMIN`, `REASSIGNED_BY_ADMIN` and `CLOSED_BY_SUPPORT` (meanings in the schema).
- Requests gain `replacesRequestId`, `replacedByRequestId` and `supportIntervention`. **App behaviour:** if `replacedByRequestId` is set, open the replacement request ("We're arranging another provider"). If `supportIntervention.status = OPEN`, show "Support is handling this job" with the support contact and hide the status buttons.
- New notification types `REQUEST_REASSIGNED` and `SUPPORT_INTERVENTION`.
- `POST …/accept` documents `403 ACCOUNT_DISABLED` for a suspended provider.
- No new endpoints and no new error codes: suspension and support decisions happen only in the admin website.

## 7c. Version 1.2 additions (UI-5, UI-7, 2026-12-09)

| Method | Path | Role | Rel. | Purpose |
|---|---|---|---|---|
| GET | `/emergency-contacts?country=LK` | Public | A | Emergency numbers with name, description, source and last-verified date. `ETag` / `304` caching. Never empty |
| GET | `/support-contacts?country=LK` | Public | A | AutoRescue support phone, WhatsApp and email. **May be empty** until the owner provides details |

**App behaviour:** the app ships with a bundled emergency list, replaces it with the server list whenever one arrives, and keeps the last one for offline use. Editing happens only in the admin website (page A12), with an audit entry. Totals are now **45 paths / 52 operations**.

## 8. Decisions (approved 2026-12-09)

| # | Item | Why | Outcome |
|---|---|---|---|
| **API-1** | **New endpoint `POST /users/me/password`** | FR-USER-02 (change password) had no endpoint in the plan | ✅ Approved |
| **API-2** | **New endpoint `POST /providers/me/submit`** | AD-04 has an explicit "Submit for review" step. Without it the profile would go to review while still half-filled | ✅ Approved |
| **API-3** | **`DELETE /devices/{deviceId}`** instead of `DELETE /devices/{token}` | Push tokens are up to 4,096 characters and shouldn't appear in URLs (URLs end up in logs). `POST /devices` returns a short `deviceId` instead | ✅ Approved |
| **API-4** | **Supporting error codes** beyond the eight approved (table in §2: validation, file and profile checks, `STALE_VERSION`, and so on) | Every refusal needs a stable code the app can react to | ✅ Approved |
| **API-5** | Job status updates must send **`version`** | Prevents two devices overwriting each other's status change (optimistic locking, ADR-06) | ✅ Approved |
| **API-6** | Public reviews show the author's **first name only** (or nothing if the account was deleted) | Privacy (DB-G) while keeping reviews trustworthy | ✅ Approved |
| **API-7** | Changing your password **returns fresh tokens for the current phone** and ends all other sessions | You stay logged in where you made the change, and everywhere else is logged out (§5.9) | ✅ Approved |

**Conditions applied (2026-12-09):**

| # | Condition | Where in `openapi.yaml` |
|---|---|---|
| API-1 | Current password required (re-authentication), rate-limited; new password validated (rules, ≠ email, ≠ current); session rules from architecture §5.9; clear `401 INVALID_CREDENTIALS` / `400 VALIDATION_ERROR` | `changeMyPassword` |
| API-2 | Every mandatory item checked before submission; `PROFILE_INCOMPLETE` lists each missing item; approval and rejection only by ADMIN in the admin website | `submitForVerification` |
| API-3 | `deviceId` is a random UUID; only the owner's devices can be removed (others → `404`); the FCM token is never in a URL, never returned, never logged | `registerDevice`, `unregisterDevice` |
| API-4 | 31 codes documented with meaning, cause and app behaviour; one error format everywhere | `ErrorCode`, `Problem`, §2 above |
| API-5 | `version` required; `409 STALE_VERSION` returns `currentStatus` and `currentVersion`; the app reloads and never retries blindly | `updateJobStatus`, `Problem` |
| API-6 | First name only; never full name, email, phone or id (SRS FR-REV-05) | `PublicReview` |
| API-7 | This phone stays logged in with fresh tokens; all other sessions revoked immediately; security notification `PASSWORD_CHANGED` (in-app/push from MVP-B, email from M10) (SRS FR-AUTH-12) | `changeMyPassword`, `Notification.type` |
