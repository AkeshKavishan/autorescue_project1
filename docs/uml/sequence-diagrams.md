# AutoRescue — Sequence Diagrams

| | |
|---|---|
| **Document** | `docs/uml/sequence-diagrams.md` |
| **Version** | **1.1, approved** 2026-12-09 (1.1: provider capacity in SD-06, from database decision DB-A) |
| **Date** | 2026-12-09 |
| **Consistent with** | SRS v1.0.1 · use-case model v1.0 · activity diagrams (approved 2026-12-09) · plan v0.4 (API, Section 6A) |

> **What is a sequence diagram?** Activity diagrams show *what* happens. Sequence diagrams show *who talks to whom, in what order*: the app, the backend's parts, the database and outside services. Time runs from top to bottom. Each arrow is a call or a message. These diagrams decide the **API calls** the app makes and the **classes** the backend needs, so the M2–M10 code follows directly from them.

**Notation.** `->>` is a call, `-->>` is the reply. `alt / else` boxes are "either/or" branches, `opt` is an optional part, `loop` repeats, and `par` means things happen at the same time. Grey `Note` boxes explain the rule behind a step (SRS IDs in brackets).

### Participants (shared by all diagrams)

| Name in diagrams | What it is | Module (plan, Section 5) |
|---|---|---|
| `App` | The Flutter mobile app | `mobile/` |
| `Web` | The admin website in a browser | Thymeleaf pages |
| `Sec` | Spring Security filters: JWT check, roles, rate limits | `common.security` |
| `AuthSvc` | Login, tokens, password reset | `auth` |
| `DiscSvc` | Provider search and ranking | `discovery` |
| `AdminSvc` | Verification, suspension, audit log | `admin` |
| `AsstSvc` | Assistance requests and the request state machine | `assistance` |
| `OfferSvc` | Offers to providers, the "offer next" routine | `assistance` |
| `Sched` | Scheduled job, every ~10 s | `assistance` |
| `NotifSvc` | Records notifications: inserts the in-app notification **and** an outbox message in the **same transaction** as the business change | `notification` |
| `Outbox` | Outbox dispatcher (scheduled, every ~5 s): sends waiting push and email messages, retries failures | `notification` |
| `DB` | PostgreSQL + PostGIS | — |
| `FCM` / `Mail` | Firebase Cloud Messaging / email service | external |

**How notifications are delivered: transactional outbox (approved 2026-12-09).** When something happens (for example `RequestAccepted`), the service records the notification **inside the same database transaction** as the change itself: one row in `notifications` (the in-app inbox) and one row in `outbox_messages` ("push this to that device"). Separately, the **outbox dispatcher** picks up waiting messages and sends them through FCM or email. This gives two guarantees:
- **Never too early:** if the transaction is rolled back, the outbox row disappears with it, so nobody is told about something that didn't happen.
- **Never lost:** if the server crashes right after the commit, or FCM is briefly down, the message is still waiting in the database and is sent (or retried) later. A plain "send after commit" would lose it.

In the diagrams, `-)NotifSvc` arrows marked *(after commit)* therefore mean "recorded in the outbox in this transaction, **sent by the dispatcher after the commit**". SD-09 shows the dispatcher.

| ID | Sequence | Use cases / activities | Release |
|---|---|---|---|
| SD-01 | Log in, call the API, refresh the token, register the device | UC-06 · AD-01 | A (device: B) |
| SD-02 | Reset a forgotten password | UC-07 · AD-02 | B |
| SD-03 | Public provider search | UC-01 · AD-03 | A |
| SD-04 | Admin approves a provider | UC-31 · AD-04 | A |
| SD-05 | Create an assistance request | UC-10 · AD-05 | B |
| SD-06 | Provider accepts an offer (incl. the race with the timeout) | UC-26 · AD-06 | B |
| SD-07 | Rejection or timeout → automatic fallback → REJECTED / EXPIRED | UC-26, UC-40, UC-41 · AD-06 | B |
| SD-08 | Job status update, customer polling, cancellation | UC-11, UC-12, UC-27, UC-28 · AD-07 | B |
| SD-09 | Outbox dispatcher: reliable push and email delivery | UC-42 | B |

---

## SD-01 Log in, authenticated call, token refresh, device registration

```mermaid
sequenceDiagram
  autonumber
  actor U as User
  participant App
  participant Sec
  participant AuthSvc
  participant DB

  U->>App: Enter email + password, tap Log in
  App->>Sec: POST /api/v1/auth/login
  Sec->>Sec: Rate limit check (NFR-SEC-05)
  Sec->>AuthSvc: login(email, password)
  AuthSvc->>DB: Find user by email (case-insensitive)
  DB-->>AuthSvc: user or nothing
  alt Wrong email or password
    AuthSvc-->>App: 401 "Email or password is incorrect" (same text for both)
  else Account SUSPENDED or DELETED (FR-AUTH-07)
    AuthSvc-->>App: 403 ACCOUNT_DISABLED
  else Correct
    AuthSvc->>AuthSvc: Create access token, ~15 min (NFR-SEC-03)
    AuthSvc->>DB: Store HASH of new random refresh token
    AuthSvc-->>App: 200 accessToken, refreshToken, role
    App->>App: Save tokens in secure storage
  end

  Note over App,Sec: Later: any protected call
  App->>Sec: GET /api/v1/vehicles (Bearer access token)
  alt Access token valid
    Sec-->>App: 200 data
  else Access token expired
    Sec-->>App: 401 TOKEN_EXPIRED
    App->>Sec: POST /api/v1/auth/refresh (refresh token)
    Sec->>AuthSvc: refresh(token)
    AuthSvc->>DB: Find token by hash
    alt Valid and unused
      AuthSvc->>DB: Revoke old token, store hash of new one (rotation)
      AuthSvc-->>App: 200 new accessToken + new refreshToken
      App->>Sec: Retry GET /api/v1/vehicles
      Sec-->>App: 200 data
    else Revoked token used again (possible theft)
      AuthSvc->>DB: Revoke ALL refresh tokens of this user
      AuthSvc-->>App: 401 SESSION_REVOKED
      App->>U: Show login screen
    end
  end

  opt MVP-B: after login (FR-NOTIF-03)
    App->>Sec: POST /api/v1/devices (FCM token)
    Sec->>DB: Upsert device token for this user
  end
```

**Design notes**
- **Reuse detection** (the last `else`, approved 2026-12-09): a refresh token is single-use. If an already-used one shows up again, someone may have copied it. The system then (1) revokes **all** of that user's refresh tokens and (2) increases the user's `token_version`. Every access token carries the version it was issued with, and `Sec` rejects tokens with an older version. So even access tokens that haven't expired yet stop working within seconds, instead of up to 15 minutes later. The same mechanism handles password change, password reset and suspension (FR-AUTH-07). The user simply logs in again on their own devices.
- Logout (`POST /auth/logout`) revokes the refresh token and deletes the device token (FR-AUTH-05, FR-NOTIF-03).

---

## SD-02 Reset a forgotten password (MVP-B)

```mermaid
sequenceDiagram
  autonumber
  actor U as User
  participant App
  participant AuthSvc
  participant DB
  participant Mail

  U->>App: Forgot password, enter email
  App->>AuthSvc: POST /api/v1/auth/password-reset/request
  AuthSvc->>DB: Find ACTIVE user by email
  alt User exists
    AuthSvc->>DB: Store HASH of single-use token, expires in 30 min
    AuthSvc-)Mail: Send email with reset link (async)
  else No such user
    AuthSvc->>AuthSvc: Do nothing
  end
  AuthSvc-->>App: 202 (identical answer either way, FR-AUTH-08)

  U->>App: Open link, enter new password
  App->>AuthSvc: POST /api/v1/auth/password-reset/confirm (token, newPassword)
  AuthSvc->>DB: Find token by hash
  alt Missing, used or expired
    AuthSvc-->>App: 400 RESET_TOKEN_INVALID
  else Valid
    AuthSvc->>DB: One transaction: save new password hash, mark token used, revoke all refresh tokens
    AuthSvc-->>App: 204
    App->>U: "Password changed. Please log in."
  end
```

---

## SD-03 Public provider search (visitor or customer)

```mermaid
sequenceDiagram
  autonumber
  actor U as Visitor or Customer
  participant App
  participant Sec
  participant DiscSvc
  participant DB

  U->>App: Choose vehicle and service, allow location
  App->>App: Get GPS fix, or let user drop a pin
  App->>Sec: GET /api/v1/providers/nearby?lat&lng&categoryId&fuelTypeId&serviceId&radiusKm=15
  Note over App,Sec: No login needed (SRS Q2). A logged-in customer may send vehicleId instead.
  Sec->>Sec: Rate limit per device/IP (NFR-SEC-05)
  alt Limit exceeded
    Sec-->>App: 429 RATE_LIMITED
  else OK
    Sec->>DiscSvc: search(criteria)
    DiscSvc->>DiscSvc: Validate: radius 1-50 km, ids exist
    DiscSvc->>DB: One PostGIS query: APPROVED + not suspended + offers service + supports vehicle + ST_DWithin both radii (FR-DISC-03)
    Note right of DB: GiST index on providers.location (NFR-PERF-02)
    DB-->>DiscSvc: Candidates with distance, rating, hours, reliability counts
    DiscSvc->>DiscSvc: Score = 0.55 distance + 0.30 rating + 0.15 reliability (BR-01)
    DiscSvc->>DiscSvc: Compute open-now in provider time zone, build "why matched"
    DiscSvc-->>App: 200 items: name, type, distanceKm (approx), rating, openNow, phone, whyMatched
    alt Empty list
      App->>U: "No providers found" + Widen radius / Change service (FR-DISC-08)
    else Results
      App->>U: List + map, Call buttons (FR-DISC-06), no ETA (FR-DISC-09)
    end
  end
```

---

## SD-04 Admin approves a provider

```mermaid
sequenceDiagram
  autonumber
  actor A as Admin
  participant Web
  participant Sec
  participant AdminSvc
  participant DB
  participant NotifSvc
  participant FCM

  A->>Web: Open verification queue
  Web->>Sec: GET /admin/providers?status=PENDING (session cookie)
  Sec->>Sec: Session valid and role ADMIN, else redirect to admin login
  Sec->>AdminSvc: listPending()
  AdminSvc->>DB: PENDING providers, oldest first
  AdminSvc-->>Web: Queue page
  A->>Web: Open provider, view documents
  Web->>AdminSvc: GET /admin/providers/{id}/documents/{docId}
  AdminSvc->>DB: Check document belongs to provider
  AdminSvc-->>Web: File stream, private, never a public URL (NFR-SEC-07)
  A->>Web: Click Approve
  Web->>Sec: POST /admin/providers/{id}/approve (CSRF token)
  Sec->>AdminSvc: approve(id, adminId)
  AdminSvc->>DB: One transaction: status PENDING to APPROVED (only if still PENDING) + audit log row (FR-ADMIN-06)
  alt No longer PENDING (another admin acted)
    AdminSvc-->>Web: "Already processed" message
  else Approved
    AdminSvc-->>Web: Redirect to queue with success message
    Note over AdminSvc,NotifSvc: Event ProviderApproved, handled after commit
    AdminSvc-)NotifSvc: ProviderApproved
    NotifSvc->>DB: Save in-app notification
    NotifSvc-)FCM: Push "Your business is approved"
  end
```

Rejection is the same flow with a required reason, a `REJECTED` status and a different notification. Suspension (FR-ADMIN-03, BR-13) also withdraws any open offer to that provider, using the "offer next" routine from SD-07.

---

## SD-05 Create an assistance request (MVP-B)

```mermaid
sequenceDiagram
  autonumber
  actor C as Customer
  participant App
  participant Sec
  participant AsstSvc
  participant DiscSvc
  participant OfferSvc
  participant DB
  participant NotifSvc
  participant FCM

  C->>App: Vehicle, problem, confirm location, pick provider, Send
  App->>App: Create Idempotency-Key (UUID), kept until a final answer
  App->>Sec: POST /api/v1/assistance-requests (Bearer, Idempotency-Key)
  Sec->>Sec: Role CUSTOMER + rate limit (NFR-SEC-05)
  Sec->>AsstSvc: create(customerId, key, body)
  AsstSvc->>DB: Request with this (customer, key) already exists?
  alt Same key seen before (FR-ASSIST-13)
    AsstSvc-->>App: 200 the existing request (no duplicate)
  else New
    AsstSvc->>DB: Active request for this customer? (BR-09)
    alt Active request exists
      AsstSvc-->>App: 409 ACTIVE_REQUEST_EXISTS (app opens that request)
    else None
      AsstSvc->>DiscSvc: isEligibleNow(provider, vehicle, service, location)
      Note right of DiscSvc: Emergency mode: also accepting requests and open now (BR-02)
      alt Not eligible anymore
        AsstSvc-->>App: 422 PROVIDER_NOT_ACCEPTING (app refreshes the list)
      else Eligible
        AsstSvc->>DB: BEGIN
        AsstSvc->>DB: Insert request PENDING, expires_at = now + 15 min, vehicle snapshot
        AsstSvc->>OfferSvc: offer(request, provider, CUSTOMER_SELECTED)
        OfferSvc->>DB: Insert attempt 1 OFFERED, deadline = min(now + 2 min, request expiry) (BR-03)
        AsstSvc->>DB: Insert status history (null to PENDING)
        AsstSvc->>DB: COMMIT
        Note over DB: Partial unique indexes reject a second active request or a second open offer, even under a race
        AsstSvc-->>App: 201 request PENDING + currentAttempt with expiresAt
        AsstSvc-)NotifSvc: OfferCreated (after commit)
        NotifSvc->>DB: Save notification for provider
        NotifSvc-)FCM: Push to provider "New request 3.2 km" (no exact location, BR-10)
      end
    end
  end
  App->>C: Status screen with countdown, polling every ~10 s (FR-ASSIST-10)
```

---

## SD-06 Provider accepts an offer

```mermaid
sequenceDiagram
  autonumber
  actor P as Provider
  participant App as Provider app
  participant Sec
  participant OfferSvc
  participant DB
  participant NotifSvc
  participant FCM
  participant CApp as Customer app

  FCM-)App: Push "New request"
  P->>App: Open offer
  App->>Sec: GET /api/v1/providers/me/offers
  Sec->>OfferSvc: openOffers(providerId)
  OfferSvc-->>App: Vehicle, problem, description, distance, area, expiresAt (no exact location or phone, BR-10)
  P->>App: Tap Accept (countdown still running)
  App->>Sec: POST /api/v1/assistance-requests/{id}/accept
  Sec->>OfferSvc: accept(requestId, providerId)
  OfferSvc->>DB: BEGIN
  OfferSvc->>DB: UPDATE attempt SET ACCEPTED WHERE request = id AND provider = me AND status = OFFERED AND expires_at > now()
  alt 0 rows updated (timed out, withdrawn, or not this provider's offer)
    OfferSvc->>DB: ROLLBACK
    OfferSvc-->>App: 409 OFFER_NO_LONGER_AVAILABLE (BR-08)
    App->>P: "This request is no longer available"
  else 1 row updated (this provider won)
    OfferSvc->>DB: UPDATE request SET ACCEPTED, assigned provider, version + 1 WHERE status = PENDING
    OfferSvc->>DB: Insert status history (PENDING to ACCEPTED, actor provider)
    OfferSvc->>DB: COMMIT
    OfferSvc-->>App: 200 full details: exact location, customer name + phone (BR-10)
    OfferSvc-)NotifSvc: RequestAccepted (after commit)
    NotifSvc-)FCM: Push to customer "Accepted by [Provider]"
    FCM-)CApp: Notification
  end
  Note over OfferSvc,DB: Race with the scheduler: both use a conditional UPDATE on the same attempt row, so only one can change it from OFFERED. The loser sees 0 rows and stops.
  Note over OfferSvc,DB: Capacity (DB-A): setting the request to ACCEPTED makes a trigger add 1 to the provider's active_jobs. If that would exceed max_concurrent_jobs, the database refuses and the transaction rolls back. The API returns 409 PROVIDER_AT_CAPACITY, and in a new transaction the attempt becomes WITHDRAWN (PROVIDER_AT_CAPACITY) and offerNext runs (SD-07).
```

---

## SD-07 Rejection or timeout → automatic fallback → REJECTED / EXPIRED

Both triggers call the **same** `OfferSvc.offerNext(request)` routine, so the rules exist in exactly one place.

```mermaid
sequenceDiagram
  autonumber
  participant PApp as Provider N app
  participant Sec
  participant Sched
  participant OfferSvc
  participant DiscSvc
  participant DB
  participant NotifSvc
  participant FCM

  par Trigger A: provider rejects
    PApp->>Sec: POST /api/v1/assistance-requests/{id}/reject (optional reason)
    Sec->>OfferSvc: reject(requestId, providerId, reason)
    OfferSvc->>DB: UPDATE attempt SET REJECTED WHERE status = OFFERED (conditional)
    OfferSvc->>OfferSvc: offerNext(request)
  and Trigger B: deadline passes
    loop Every ~10 s (acted on within 15 s, NFR-PERF-03)
      Sched->>DB: SELECT due OFFERED attempts FOR UPDATE SKIP LOCKED
      Sched->>OfferSvc: timeOut(attempt)
      OfferSvc->>DB: UPDATE attempt SET TIMED_OUT WHERE status = OFFERED (conditional)
      OfferSvc-)NotifSvc: OfferWithdrawn to provider N
      OfferSvc->>OfferSvc: offerNext(request)
    end
  end

  Note over OfferSvc: offerNext(request), BR-03 to BR-07
  alt Request expiry passed (BR-04)
    OfferSvc->>DB: Request PENDING to EXPIRED + history
    OfferSvc-)NotifSvc: RequestClosed EXPIRED to customer, with alternatives (FR-ASSIST-14)
  else Attempts already = max (5)
    OfferSvc->>DB: Request to REJECTED, close_reason MAX_ATTEMPTS + history
    OfferSvc-)NotifSvc: RequestClosed REJECTED to customer, with alternatives
  else Try the next provider
    OfferSvc->>DiscSvc: findBestEligibleNow(request, exclude = all providers already tried)
    DiscSvc->>DB: Same PostGIS matching as SD-03, emergency mode
    DiscSvc-->>OfferSvc: best candidate or none
    alt None
      OfferSvc->>DB: Request to REJECTED, close_reason NO_ELIGIBLE_PROVIDER + history
      OfferSvc-)NotifSvc: RequestClosed REJECTED to customer, with alternatives
    else Candidate found
      OfferSvc->>DB: Insert attempt N+1 OFFERED, AUTO_NEXT, deadline = min(now + 2 min, request expiry)
      Note right of DB: UNIQUE(request, provider) stops a repeat offer, one-open-offer index stops two at once (BR-07)
      OfferSvc-)NotifSvc: OfferCreated to provider N+1
      OfferSvc-)NotifSvc: "Contacting another provider (N+1 of up to 5)" to customer
    end
  end
  NotifSvc-)FCM: Pushes for all events above (after commit)

  Note over Sched,DB: Separate check, same loop: PENDING requests past their expiry with an OFFERED attempt get that attempt WITHDRAWN and the request EXPIRED (UC-41). Both sides are notified.
```

---

## SD-08 Job status updates, customer polling, cancellation

```mermaid
sequenceDiagram
  autonumber
  actor P as Provider
  participant PApp as Provider app
  participant Sec
  participant AsstSvc
  participant DB
  participant NotifSvc
  participant CApp as Customer app
  actor C as Customer

  P->>PApp: Tap "On the way"
  PApp->>Sec: PATCH /api/v1/assistance-requests/{id}/status {status: ON_THE_WAY}
  Sec->>AsstSvc: changeStatus(id, providerId, ON_THE_WAY)
  AsstSvc->>AsstSvc: Caller is the assigned provider? Transition legal? (state machine)
  alt Illegal transition (e.g. ACCEPTED to COMPLETED)
    AsstSvc-->>PApp: 409 ILLEGAL_TRANSITION
  else Legal
    AsstSvc->>DB: Update status where version matches (optimistic lock) + history
    AsstSvc-->>PApp: 200
    AsstSvc-)NotifSvc: StatusChanged (after commit) then push to customer
  end

  loop Every ~10 s while the status screen is open (FR-ASSIST-10)
    CApp->>Sec: GET /api/v1/assistance-requests/{id}
    Sec->>AsstSvc: get(id, customerId)
    AsstSvc-->>CApp: status, provider name + phone, timeline
  end
  Note over CApp: Polling makes the screen correct even if a push never arrives (A-03)

  opt Customer cancels before the provider arrives (FR-ASSIST-11)
    C->>CApp: Cancel, enter reason
    CApp->>Sec: POST /api/v1/assistance-requests/{id}/cancel {reason}
    Sec->>AsstSvc: cancel(id, customerId, reason)
    alt Status is ACCEPTED or ON_THE_WAY
      AsstSvc->>DB: Request to CANCELLED + history
      AsstSvc-)NotifSvc: RequestCancelled to provider
      AsstSvc-->>CApp: 200
    else Status is ARRIVED or later
      AsstSvc-->>CApp: 409 CANCEL_NOT_ALLOWED ("Please contact support")
    end
  end
```

A **provider cancelling** an accepted job (UC-28) is the same call, made by the assigned provider, with the same time window and a required reason. The customer is notified.

Cancelling while `PENDING` follows SD-07's withdrawal path: the open attempt becomes `WITHDRAWN`, the request becomes `CANCELLED`, and the provider is told. No reason is needed at that point.

---

## SD-09 Outbox dispatcher: reliable push and email delivery (MVP-B)

```mermaid
sequenceDiagram
  autonumber
  participant Svc as Any service (e.g. OfferSvc)
  participant DB
  participant Outbox as Outbox dispatcher
  participant FCM
  participant Mail

  Svc->>DB: BEGIN
  Svc->>DB: Business change (e.g. request ACCEPTED + history)
  Svc->>DB: Insert notification (in-app inbox) + outbox_messages row (status PENDING)
  Svc->>DB: COMMIT (all or nothing)

  loop Every ~5 s
    Outbox->>DB: SELECT up to 50 PENDING messages due now FOR UPDATE SKIP LOCKED
    loop Each message
      alt Push message
        Outbox->>FCM: Send to each device token of the user (message id included)
        alt Sent
          Outbox->>DB: status SENT, sent_at = now
        else Token no longer valid
          Outbox->>DB: Delete that device token, mark SENT for the rest
        else Temporary failure (network, FCM 5xx)
          Outbox->>DB: attempts + 1, next_attempt_at = now + backoff (30 s, 2 min, 10 min...)
        end
      else Email message (password reset)
        Outbox->>Mail: Send email
        Outbox->>DB: SENT, or retry with backoff
      end
    end
    Outbox->>DB: Messages over max attempts (e.g. 8) become FAILED and are logged for the admin
  end
```

**Notes**
- **At-least-once delivery:** after a crash between sending and marking `SENT`, a message may rarely be sent twice. The app ignores a notification whose message id it has already shown.
- **Push is only a hint.** The in-app notification list and the status-screen polling (SD-08) are always correct, even if every push fails (SRS A-03).
- `SKIP LOCKED` lets the dispatcher run safely even if a second backend instance is added later.

---

## Consistency check

Every rule below was checked against the approved documents. **✅ = consistent.**

| Rule | SRS v1.0.1 | Use cases v1.0 | Activity diagrams | Sequence diagram |
|---|---|---|---|---|
| Discovery without login, rate-limited | FR-DISC-10, FR-AUTH-11, NFR-SEC-05 | UC-01 (Visitor) | AD-03 | SD-03 ✅ |
| Same message for wrong email or password | — (security practice) | UC-06 | AD-01 | SD-01 ✅ |
| Password reset: 30 min, single use, identical reply | FR-AUTH-08 | UC-07 | AD-02 | SD-02 ✅ |
| Refresh tokens rotate, stored hashed | NFR-SEC-03 | UC-06 | — | SD-01 ✅ |
| Only APPROVED providers searchable | FR-PROV-08, BR-13 | UC-31 | AD-04 | SD-03, SD-04 ✅ |
| Ranking 0.55 / 0.30 / 0.15 | BR-01 | UC-01 | AD-03 | SD-03 ✅ |
| No ETA shown | FR-DISC-09 | UC-01 | AD-03 | SD-03 ✅ |
| One active request per customer | BR-09, FR-ASSIST-12 | UC-10 (0b) | AD-05 | SD-05 ✅ |
| Idempotent create | FR-ASSIST-13 | UC-10 (8a) | AD-05 | SD-05 ✅ |
| One provider at a time, never repeated | FR-ASSIST-03, BR-07 | UC-10, UC-40 | AD-06 | SD-05, SD-07 ✅ |
| Attempt 2 min, capped at the 15 min request expiry | BR-03 | UC-40 | AD-06 | SD-05, SD-07 ✅ |
| Max 5 attempts → REJECTED | BR-05 | UC-40 (4) | AD-06 | SD-07 ✅ |
| No eligible provider left → REJECTED | BR-05 | UC-40 (7) | AD-06 | SD-07 ✅ |
| Expiry → EXPIRED, open offer WITHDRAWN | BR-04 | UC-41 | AD-06 | SD-07 ✅ |
| A rejection or timeout ends only the attempt | BR-06 | UC-26 (2a), UC-40 | AD-06 | SD-07 ✅ |
| Late accept refused | BR-08 | UC-26 (3a) | AD-06 | SD-06 ✅ |
| Exact location and phone only after accept | BR-10 | UC-26 | AD-06 | SD-05, SD-06 ✅ |
| Timeout acted on within 15 s | NFR-PERF-03 | UC-40 | AD-06 | SD-07 ✅ |
| Status screen polls (push not trusted) | FR-ASSIST-10, A-03 | UC-11 | AD-05 | SD-08 ✅ |
| Cancel only before arrival, reason after acceptance | FR-ASSIST-11 (v1.0.1) | UC-12, UC-28 | AD-07 | SD-08 ✅ |
| Admin actions audited | FR-ADMIN-06 | UC-31 | AD-04 | SD-04 ✅ |
| Notifications never sent for rolled-back changes, never lost | FR-NOTIF-01…02, A-03 | UC-42 | — | SD-09 (outbox) ✅ |
| Suspended or compromised sessions stop quickly | FR-AUTH-07, NFR-SEC-03 | UC-06, UC-32 | — | SD-01 (token_version) ✅ |
| Documents private | NFR-SEC-07 | UC-31 | AD-04 | SD-04 ✅ |

**Inconsistencies found:** none.

**Design details added here (no conflict with any approved document):**
All four were **approved on 2026-12-09**, with these technical conditions:
1. **Refresh-token reuse detection** (SD-01) revokes all of the user's refresh tokens **and** increases `token_version`, so the user's access tokens stop working too.
2. **Transactional outbox** (SD-09): notifications are recorded in the same transaction as the change and sent by a retrying dispatcher, so none is sent too early or lost.
3. **Atomic state transitions:** every change to an offer or request (accept, reject, timeout, cancel, status update) is a single conditional `UPDATE … WHERE status = <expected>` inside a transaction. Partial unique indexes and optimistic locking (`version`) are the database's safety net, so there's never a duplicate assignment (SD-06, SD-07, SD-08).
4. **Seven new error codes**, which **must** appear in the API specification (M1 step 7): `ACCOUNT_DISABLED`, `TOKEN_EXPIRED`, `SESSION_REVOKED`, `RESET_TOKEN_INVALID`, `OFFER_NO_LONGER_AVAILABLE`, `ILLEGAL_TRANSITION`, `CANCEL_NOT_ALLOWED`.

**Next (M1 step 5):** the architecture document. It fixes the backend's package layout, the two security filter chains, configuration and secrets handling, and the deployment picture.
