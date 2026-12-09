# AutoRescue — Request and Offer State Machines

| | |
|---|---|
| **Document** | `docs/04-request-state-machine.md` |
| **Version** | **1.0, approved** 2026-12-09 (SM-1…SM-5 with conditions) |
| **Date** | 2026-12-09 |
| **Consistent with** | SRS v1.0.4 · activity diagrams AD-06/07 · sequence diagrams SD-05…09 v1.1 · architecture v1.3 · database v1.1 · API v1.1 |
| **Validated** | The tables are a machine-readable model, checked automatically against the database, the API and the approved diagrams. The suspension rules were tested on a real PostGIS database, including **two-session races in both orders** (§9) |

### Change log
| Version | Date | Change |
|---|---|---|
| 1.0 | 2026-12-09 | SM-1 suspension and support interventions (§3.2), SM-2…SM-5 confirmed, re-validated |
| 0.1 | 2026-12-09 | First draft |

> **What is a state machine?** An assistance request is always in exactly one **state** (for example `PENDING` or `ARRIVED`). A **transition** is a move from one state to another. This document is the complete list of allowed moves: who may make each one, what must be true first (**guards**), and what happens as a result (**effects**). **Anything not in the list is refused.** It drives the backend code (ADR-06), the M9 tests, and the app's buttons: a button appears only if its move is allowed.

There are **two linked state machines**: the **request** (the customer's breakdown, 9 states) and the **attempt** (one offer to one provider, 5 states). A request has one or more attempts, one at a time.

---

## 1. States

### 1.1 Request states

| State | Meaning | Active? | Final? |
|---|---|---|---|
| `PENDING` | Looking for a provider: one offer open at a time (≤ 2 min each, ≤ 15 min total) | ✅ | |
| `ACCEPTED` | A provider took the job | ✅ | |
| `ON_THE_WAY` | Provider travelling | ✅ | |
| `ARRIVED` | Provider at the vehicle | ✅ | |
| `IN_PROGRESS` | Work under way (roadside or at the workshop) | ✅ | |
| `COMPLETED` | Job done (by the provider, or closed by support) | | ✅ |
| `REJECTED` | No provider could take it before the deadline (BR-05) | | ✅ |
| `EXPIRED` | 15 minutes passed without acceptance (BR-04) | | ✅ |
| `CANCELLED` | Cancelled by the customer, the provider, or an admin or support decision | | ✅ |

"Active" states count for **one active request per customer** (BR-09). `ACCEPTED`…`IN_PROGRESS` also count towards the **provider's capacity** (BR-14).

**Support intervention** is a **flag on the request, not a state** (`intervention_status`: `NONE` → `OPEN` → `RESOLVED`). It marks an ongoing job that support must handle (§3.2). While it's `OPEN`, the customer and provider apps show "Support is handling this job" with the support contact, and the job stays in its current state until an admin decides.

### 1.2 Attempt (offer) states

| State | Meaning | Final? | Counts for the provider's reliability? |
|---|---|---|---|
| `OFFERED` | Waiting for this provider's answer (countdown running) | | — |
| `ACCEPTED` | Provider accepted | ✅ | ✅ accepted |
| `REJECTED` | Provider declined | ✅ | ✅ rejected |
| `TIMED_OUT` | No answer within the deadline | ✅ | ✅ timed out |
| `WITHDRAWN` | Ended for a reason **not** the provider's fault: request cancelled or expired, provider suspended or at capacity | ✅ | ❌ not counted |

---

## 2. Diagrams

### 2.1 Request: customer, provider and system moves

```mermaid
stateDiagram-v2
  [*] --> PENDING: R1 customer creates
  PENDING --> PENDING: R2 offer to next provider
  PENDING --> ACCEPTED: R3 provider accepts
  PENDING --> REJECTED: R4 no eligible provider / R5 max attempts
  PENDING --> EXPIRED: R6 15 min passed
  PENDING --> CANCELLED: R7 customer cancels
  ACCEPTED --> ON_THE_WAY: R8 provider
  ACCEPTED --> IN_PROGRESS: R9 provider (workshop job)
  ON_THE_WAY --> ARRIVED: R10 provider
  ARRIVED --> IN_PROGRESS: R11 provider
  IN_PROGRESS --> COMPLETED: R12 provider only (SM-4)
  ACCEPTED --> CANCELLED: R13 customer / R14 provider (reason)
  ON_THE_WAY --> CANCELLED: R15 customer / R16 provider (reason)
  COMPLETED --> [*]
  REJECTED --> [*]
  EXPIRED --> [*]
  CANCELLED --> [*]
```

No move goes backwards (SM-3), and nobody can cancel after `ARRIVED`. Those cases go to support (§2.2).

### 2.2 Request: admin and support moves (SM-1, SM-3)

```mermaid
stateDiagram-v2
  PENDING --> CANCELLED: R17 customer suspended (CANCELLED_BY_ADMIN)
  ACCEPTED --> CANCELLED: R18 provider suspended (REASSIGNED_BY_ADMIN)
  CANCELLED --> NEW_PENDING: R19 replacement request created
  ON_THE_WAY --> SUPPORT: provider or customer suspended, intervention OPEN (no status change)
  SUPPORT --> CANCELLED: S1 reassign (REASSIGNED_BY_ADMIN) + R19, or S3 cancel (CLOSED_BY_SUPPORT)
  SUPPORT --> COMPLETED: S2 close as completed (CLOSED_BY_SUPPORT)
  SUPPORT --> ON_THE_WAY: S4 correction to an earlier status (audited)
  note right of SUPPORT
    SUPPORT = the job keeps its state (ON_THE_WAY, ARRIVED or IN_PROGRESS)
    with intervention_status OPEN until an admin decides
  end note
```

### 2.3 Attempt

```mermaid
stateDiagram-v2
  [*] --> OFFERED: A1 created by R1, R2 or R19
  OFFERED --> ACCEPTED: A2 provider accepts in time, capacity free, provider APPROVED
  OFFERED --> REJECTED: A3 provider declines
  OFFERED --> TIMED_OUT: A4 deadline passed
  OFFERED --> WITHDRAWN: A5 cancelled, expired, suspended or at capacity
  ACCEPTED --> [*]
  REJECTED --> [*]
  TIMED_OUT --> [*]
  WITHDRAWN --> [*]
```

---

## 3. Request transition tables

### 3.1 Customer, provider and system moves

Every allowed move. **Anything else returns `409 ILLEGAL_TRANSITION`** (or the more specific code in §6).

| # | From | To | Who | Trigger | Guards (must be true) | Effects (same transaction) | `close_reason` | History `reason_code` | Notifications (via outbox) |
|---|---|---|---|---|---|---|---|---|---|
| **R1** | (new) | **PENDING** | Customer | POST /assistance-requests | customer role; no active request (BR-09); new idempotency key; chosen provider eligible now incl. capacity (BR-02, BR-14) | attempt #1 OFFERED (A1); expires_at = now+15 min; settings snapshot | — | CREATED | provider: OFFER_CREATED |
| **R2** | PENDING | **PENDING** | System | offer-next after A3/A4/A5(capacity or suspension) | request not expired; attempts < max; an eligible untried provider exists | old attempt closed; new attempt OFFERED (A1, AUTO_NEXT); attempt_count+1 | — | — (not a status change; recorded in attempts) | customer: REQUEST_FALLBACK; new provider: OFFER_CREATED |
| **R3** | PENDING | **ACCEPTED** | Provider (offered) | POST …/accept | caller holds the OFFERED attempt; before its deadline; capacity free | attempt ACCEPTED (A2); assigned_provider_id set; active_jobs+1 (trigger); exact location + phones revealed (BR-10) | — | OFFER_ACCEPTED | customer: REQUEST_ACCEPTED |
| **R4** | PENDING | **REJECTED** | System | offer-next finds no candidate | no eligible untried provider (before expiry) | — | NO_ELIGIBLE_PROVIDER | NO_ELIGIBLE_PROVIDER | customer: REQUEST_CLOSED (+ alternatives) |
| **R5** | PENDING | **REJECTED** | System | offer-next at the attempt limit | attempt_count = max_attempts (5, or 1 if autoFallback=false) | — | MAX_ATTEMPTS | MAX_ATTEMPTS | customer: REQUEST_CLOSED (+ alternatives) |
| **R6** | PENDING | **EXPIRED** | System (RequestExpiryJob) | request expiry passed | now ≥ expires_at | open attempt WITHDRAWN (A5, REQUEST_EXPIRED) | REQUEST_EXPIRED | REQUEST_EXPIRED | customer: REQUEST_CLOSED; provider: OFFER_WITHDRAWN |
| **R7** | PENDING | **CANCELLED** | Customer | POST …/cancel | owner; reason optional | open attempt WITHDRAWN (A5, REQUEST_CANCELLED) | CANCELLED_BY_CUSTOMER | CUSTOMER_CANCELLED | provider: OFFER_WITHDRAWN |
| **R8** | ACCEPTED | **ON_THE_WAY** | Provider (assigned) | PATCH …/status | assigned provider; version matches | — | — | PROVIDER_UPDATE | customer: REQUEST_STATUS_CHANGED |
| **R9** | ACCEPTED | **IN_PROGRESS** | Provider (assigned) | PATCH …/status | assigned provider; version matches (workshop job) | — | — | PROVIDER_UPDATE | customer: REQUEST_STATUS_CHANGED |
| **R10** | ON_THE_WAY | **ARRIVED** | Provider (assigned) | PATCH …/status | assigned provider; version matches | — | — | PROVIDER_UPDATE | customer: REQUEST_STATUS_CHANGED |
| **R11** | ARRIVED | **IN_PROGRESS** | Provider (assigned) | PATCH …/status | assigned provider; version matches | — | — | PROVIDER_UPDATE | customer: REQUEST_STATUS_CHANGED |
| **R12** | IN_PROGRESS | **COMPLETED** | Provider (assigned) | PATCH …/status | assigned provider; version matches | closed_at; active_jobs−1 (trigger); review becomes possible (BR-11) | COMPLETED | JOB_COMPLETED | customer: REQUEST_STATUS_CHANGED (+ review prompt) |
| **R13** | ACCEPTED | **CANCELLED** | Customer | POST …/cancel | owner; reason required | closed_at; active_jobs−1 | CANCELLED_BY_CUSTOMER | CUSTOMER_CANCELLED | provider: REQUEST_CANCELLED |
| **R14** | ACCEPTED | **CANCELLED** | Provider (assigned) | POST …/cancel | assigned provider; reason required | closed_at; active_jobs−1 | CANCELLED_BY_PROVIDER | PROVIDER_CANCELLED | customer: REQUEST_CANCELLED (+ alternatives) |
| **R15** | ON_THE_WAY | **CANCELLED** | Customer | POST …/cancel | owner; reason required | closed_at; active_jobs−1 | CANCELLED_BY_CUSTOMER | CUSTOMER_CANCELLED | provider: REQUEST_CANCELLED |
| **R16** | ON_THE_WAY | **CANCELLED** | Provider (assigned) | POST …/cancel | assigned provider; reason required | closed_at; active_jobs−1 | CANCELLED_BY_PROVIDER | PROVIDER_CANCELLED | customer: REQUEST_CANCELLED (+ alternatives) |

**R2 is not a status change** (the request stays `PENDING`), so it writes no history row. The attempts table records it.

### 3.2 Admin and support moves (SM-1, SM-3)

These happen **only in the admin website**, always with a **mandatory reason**, an **audit log entry** (admin, action, reason, affected request, time) and a **history row** with actor `ADMIN`.

| # | From | To | Who | Trigger | Guards (must be true) | Effects (same transaction) | `close_reason` | History `reason_code` | Notifications (via outbox) |
|---|---|---|---|---|---|---|---|---|---|
| **R17** | PENDING | **CANCELLED** | Admin (suspends the customer) | admin website: suspend account | customer suspended; same transaction | open attempt WITHDRAWN (A5, REQUEST_CANCELLED); audit | CANCELLED_BY_ADMIN | ACCOUNT_SUSPENDED | provider: OFFER_WITHDRAWN |
| **R18** | ACCEPTED | **CANCELLED** | Admin (suspends the assigned provider) | admin website: suspend provider | provider suspended; job not yet ON_THE_WAY | active_jobs−1; **replacement request** created (R19); audit | REASSIGNED_BY_ADMIN | REASSIGNED | customer: REQUEST_REASSIGNED |
| **R19** | (new) | **PENDING** | System (for the admin) | created by R18 or S1 | old request closed in the same transaction; same customer, vehicle, problem, location; fresh 15 min / 2 min / 5 attempts; replaces_request_id = old | offered to the next eligible provider (offer-next) | — | REPLACEMENT_CREATED | provider: OFFER_CREATED |
| **S1** | ON_THE_WAY/ARRIVED/IN_PROGRESS | **CANCELLED** | Admin (support decision) | admin website: resolve intervention → Reassign | intervention OPEN; reason required | active_jobs−1; intervention RESOLVED; replacement request (R19); audit | REASSIGNED_BY_ADMIN | REASSIGNED | customer: REQUEST_REASSIGNED; provider: REQUEST_CANCELLED |
| **S2** | ON_THE_WAY/ARRIVED/IN_PROGRESS | **COMPLETED** | Admin (support decision) | admin website: resolve intervention → Close as completed | intervention OPEN or a support case; reason required | active_jobs−1; intervention RESOLVED; review allowed; audit | CLOSED_BY_SUPPORT | SUPPORT_CLOSED | customer and provider: REQUEST_STATUS_CHANGED |
| **S3** | ACCEPTED/ON_THE_WAY/ARRIVED/IN_PROGRESS | **CANCELLED** | Admin (support decision) | admin website: resolve → Cancel | reason required | active_jobs−1; intervention RESOLVED; audit | CLOSED_BY_SUPPORT | SUPPORT_CANCELLED | customer and provider: REQUEST_CANCELLED |
| **S4** | ON_THE_WAY/ARRIVED/IN_PROGRESS | **ACCEPTED/ON_THE_WAY/ARRIVED** | Admin (support correction, SM-3) | admin website: correct status | reason required; target is an earlier active status | history row (ADMIN, SUPPORT_CORRECTION); audit; no counters change | — | SUPPORT_CORRECTION | customer and provider: REQUEST_STATUS_CHANGED |

**What a suspension does, step by step (one atomic transaction):**

| Account suspended | Request or job state | What happens | Close reason |
|---|---|---|---|
| **Customer** | `PENDING` (not accepted) | Request cancelled; the open offer is withdrawn and the provider told | `CANCELLED_BY_ADMIN` |
| Customer | `ACCEPTED` … `IN_PROGRESS` | **Not cancelled automatically.** Intervention `OPEN` (`CUSTOMER_SUSPENDED`); the provider is told support will contact them | Set by the support decision |
| **Provider** | Open **offers** | Each offer `WITHDRAWN` (`PROVIDER_SUSPENDED`), then offer-next moves the request to the next eligible provider | — (request continues) |
| Provider | `ACCEPTED` (not on the way yet) | Job closed and a **replacement request** created for the same customer (fresh timers) and offered to the next eligible provider. The customer is told immediately | `REASSIGNED_BY_ADMIN` |
| Provider | `ON_THE_WAY`, `ARRIVED`, `IN_PROGRESS` | **Not silently cancelled.** Intervention `OPEN` (`PROVIDER_SUSPENDED`); the customer is told immediately that support is arranging help. An admin then chooses S1 (reassign), S2 (close as completed), S3 (cancel) or S4 (correct) | Set by the support decision |
| Provider | Any | Status `SUSPENDED`: no new offers, and **cannot accept** (database-enforced, even in a race). Sessions revoked (refresh immediately, access ≤ 30 s) | — |

**Why a replacement request instead of moving the job back to `PENDING`:** moving backwards would break SM-3 and blur the history. A new request gives the customer fresh 15-minute and 2-minute timers and keeps both records clean, and `replaces_request_id` links them. The customer's app simply follows the link to the new request.

---

## 4. Attempt transition table

| # | From | To | Who | Trigger | Guards | Effects |
|---|---|---|---|---|---|---|
| **A1** | (new) | **OFFERED** | System | created with R1 or R2 | deadline = min(now + attempt timeout, request expiry); one open offer per request; provider never offered this request before | — |
| **A2** | OFFERED | **ACCEPTED** | Provider (offered) | POST …/accept (R3) | still OFFERED; now < expires_at; capacity free (else A5 PROVIDER_AT_CAPACITY) | offers_accepted+1 |
| **A3** | OFFERED | **REJECTED** | Provider (offered) | POST …/reject | still OFFERED; reason optional | offers_rejected+1; then offer-next (R2/R4/R5/R6) |
| **A4** | OFFERED | **TIMED_OUT** | System (OfferTimeoutJob) | deadline passed (≤ 15 s late) | still OFFERED; now ≥ expires_at | offers_timed_out+1; provider: OFFER_WITHDRAWN; then offer-next |
| **A5** | OFFERED | **WITHDRAWN** | System | request cancelled (R7, R17) or expired (R6); provider suspended; provider at capacity on accept | still OFFERED; withdraw_reason ∈ {REQUEST_CANCELLED, REQUEST_EXPIRED, PROVIDER_SUSPENDED, PROVIDER_AT_CAPACITY} | not counted against the provider; offer-next unless the request itself ended |

---

## 5. How the two machines work together: the "offer-next" routine

Whenever an open attempt ends **without** acceptance (A3 rejected, A4 timed out, or A5 withdrawn because the provider was suspended or at capacity), the system runs **offer-next** in the same transaction (SD-07):

```
if now >= request.expires_at          → R6  EXPIRED
else if attempt_count >= max_attempts → R5  REJECTED (MAX_ATTEMPTS)
else find the best eligible provider now (APPROVED, accepting, free capacity, open, in range),
     excluding all providers already tried for this request
     found     → R2  new attempt OFFERED (A1, AUTO_NEXT), deadline = min(now + 2 min, expires_at)
     not found → R4  REJECTED (NO_ELIGIBLE_PROVIDER)
```

If the attempt was withdrawn **because the request itself ended** (R6 expired, R7 or R17 cancelled), offer-next does **not** run.

**SM-2: "only try my chosen provider"** (`autoFallback = false`) is stored as `max_attempts = 1` at creation, so no new field is needed. If that provider declines or times out, R5 closes the request as `REJECTED` (`MAX_ATTEMPTS`) and the customer sees the alternatives.

**SM-5: provider switches availability off:** no **new** offers are sent to them (offer-next and creation require `accepting_requests`). An offer **already open** to them is **not** withdrawn: they can still answer it, and otherwise it times out normally (A4).

---

## 6. Error mapping

| Situation | Response |
|---|---|
| Transition not in the table (e.g. `ACCEPTED` → `COMPLETED`, or anything from a final state) | `409 ILLEGAL_TRANSITION` (+ `currentStatus`) |
| Customer or provider cancels at `ARRIVED`/`IN_PROGRESS`, or after the request closed | `409 CANCEL_NOT_ALLOWED` |
| Accept or reject arrives after timeout or withdrawal, or from a provider without the offer | `409 OFFER_NO_LONGER_AVAILABLE` |
| Accept would exceed capacity | `409 PROVIDER_AT_CAPACITY` → A5 + offer-next |
| Suspended provider tries to accept (inside the ≤ 30 s token window) | `403 ACCOUNT_DISABLED`; the database refuses the job even if the check is passed (§9) |
| Provider tries to undo a step (e.g. ARRIVED → ON_THE_WAY) | `409 ILLEGAL_TRANSITION`: corrections only through support (S4, SM-3) |
| Status update with an old `version` | `409 STALE_VERSION` (+ `currentStatus`, `currentVersion`) |
| Wrong person (not the owner / not the assigned provider) | `404 NOT_FOUND` |
| Second active request | `409 ACTIVE_REQUEST_EXISTS` |
| Cancel after acceptance without a reason | `400 VALIDATION_ERROR` |

---

## 7. What happens when two things happen at the same moment (race matrix)

Every transition is one **conditional UPDATE** (`… WHERE status = <expected>`) inside a transaction (ADR-06). When two events race, the database lets exactly one change the row; the other finds 0 rows and gets the answer below.

| Event 1 | Event 2 (same moment) | Outcome | Guaranteed by |
|---|---|---|---|
| Provider accepts | Offer deadline passes (timeout job) | Whichever commits first wins: **either** accepted **or** timed out, never both. The loser gets `OFFER_NO_LONGER_AVAILABLE` or does nothing | Conditional UPDATE on the attempt (database test 15) |
| Provider accepts | Customer cancels (`PENDING`) | Either accepted, then the cancel becomes R13 (needs a reason, else 400), **or** cancelled, then the accept gets `OFFER_NO_LONGER_AVAILABLE` | Conditional UPDATEs on request and attempt |
| Provider accepts | Request expiry job | Either accepted **or** expired, never both | Same |
| Provider accepts request X | Same provider accepts request Y, capacity 1 | One succeeds; the other gets `PROVIDER_AT_CAPACITY` and Y moves to the next provider | Capacity CHECK + trigger (database test 21, real race) |
| Two providers | Accept the same request | Impossible: only one attempt is `OFFERED` at a time | Unique index, one open offer (database test 3) |
| Provider rejects | Timeout job | One outcome recorded, offer-next runs **once** | Conditional UPDATE + `SKIP LOCKED` |
| Admin suspends a provider | That provider accepts an offer | **Suspension first:** the accept finds the offer withdrawn → `OFFER_NO_LONGER_AVAILABLE`. **Accept first:** the suspension waits, then sees the accepted job and moves it to a replacement request (R18/R19). Never a job for a suspended provider | Provider row lock + `PROVIDER_NOT_ACTIVE` check in the capacity trigger (§9, real two-session tests, both orders) |
| Provider: "Arrived" | Customer cancels (`ON_THE_WAY`) | Either arrived, then the cancel gets `CANCEL_NOT_ALLOWED`, **or** cancelled, then the update gets `ILLEGAL_TRANSITION` | Optimistic `version` + conditional UPDATE |
| Two devices of the same provider | Send different status updates | First wins; second gets `STALE_VERSION` and reloads | `version` column |
| Customer double-taps "Send" | — | One request (same `Idempotency-Key`) | Unique (customer, key) (database test 2) |

---

## 8. Test cases for M9

Each becomes an automated test (Testcontainers + PostGIS) in M9. All of them must pass before MVP-B is released.

| ID | Test | Expected |
|---|---|---|
| SM-T01…T16 | Each transition R1–R16 from its valid starting state, by the allowed actor | New state, effects, history row and notifications exactly as in §3 |
| SM-T17 | Every **illegal** request pair (67 combinations, generated) | `409 ILLEGAL_TRANSITION` / `CANCEL_NOT_ALLOWED`, nothing changed |
| SM-T18 | Every attempt transition A1–A5 | As in §4, counters correct |
| SM-T19 | Wrong actor for each transition (other customer, other provider) | `404`, nothing changed |
| SM-T20 | Accept 1 s after the deadline | `OFFER_NO_LONGER_AVAILABLE` |
| SM-T21 | Accept vs. timeout, run concurrently 100 times | Every run ends with exactly one outcome |
| SM-T22 | Capacity 1, two accepts concurrently | One ACCEPTED, one `PROVIDER_AT_CAPACITY` + offer-next |
| SM-T23 | Five providers all time out | Five attempts `TIMED_OUT`, request `REJECTED` (`MAX_ATTEMPTS`) |
| SM-T24 | Only two eligible providers, both reject | Request `REJECTED` (`NO_ELIGIBLE_PROVIDER`) |
| SM-T25 | 15 minutes pass with an offer open | Attempt `WITHDRAWN`, request `EXPIRED`, both notified |
| SM-T26 | Last attempt's deadline is capped at the request expiry | `attempt.expires_at = request.expires_at` |
| SM-T27 | `autoFallback = false`, provider declines | Request `REJECTED` (`MAX_ATTEMPTS`), no second offer |
| SM-T28 | Settings changed while a request is pending | The request keeps its own snapshot (DB-C) |
| SM-T29 | Completion and cancellation free capacity | `active_jobs` decreases |
| SM-T30 | Notifications for each transition | Outbox rows exactly as in §3, none on rollback |
| SM-T31 | Stale `version` | `STALE_VERSION` with current values |
| SM-T32 | Reconciliation after the whole suite | `v_provider_stats_mismatch` empty |
| SM-T33 | Suspend a customer with a PENDING request | `CANCELLED` / `CANCELLED_BY_ADMIN`, offer withdrawn, audit |
| SM-T34 | Suspend a customer with an ongoing job | Intervention `OPEN` (`CUSTOMER_SUSPENDED`), no status change |
| SM-T35 | Suspend a provider: open offer, ACCEPTED job and ON_THE_WAY job together | Offer withdrawn + offer-next; ACCEPTED → `REASSIGNED_BY_ADMIN` + replacement; ON_THE_WAY → intervention `OPEN`; audit for each |
| SM-T36 | Suspension and acceptance concurrently, both orders, 100 runs | Never a job for a suspended provider |
| SM-T37 | Resolve an intervention: reassign, close as completed, cancel, correct | As S1–S4, with intervention `RESOLVED`, reason, audit |
| SM-T38 | Provider tries a backward step through the API | `409 ILLEGAL_TRANSITION` |
| SM-T39 | Provider switches availability off with an offer open | Offer stays; can still be accepted; otherwise times out normally (SM-5) |
| SM-T40 | `autoFallback = false` | `max_attempts = 1` stored; one offer only (SM-2) |

---

## 9. Validation results

### 9.1 Model checks (automatic)

| Check | Result |
|---|---|
| Request states = database `CHECK` list = API enum; attempt states likewise | ✅ identical (9 and 5) |
| Close reasons used = database list (incl. `CANCELLED_BY_ADMIN`, `REASSIGNED_BY_ADMIN`, `CLOSED_BY_SUPPORT`) = API enum | ✅ |
| Every state reachable; final states have no way out | ✅ |
| Customer and provider moves = the approved diagrams (plan §5, AD-06/07, SD-05…08) | ✅ same 12 moves |
| **SM-3:** no backward move is available to customers or providers | ✅ none |
| **SM-4:** only the provider (or an audited support decision) reaches `COMPLETED` | ✅ |
| Customer and provider can't cancel after arrival (FR-ASSIST-11) | ✅ |
| Move combinations a customer or provider can never make (refused by the backend) | 69, all tested by SM-T17 |

### 9.2 Database tests (real PostgreSQL + PostGIS)

| # | Test | Result |
|---|---|---|
| 38 | Suspend a provider with an open offer, an ACCEPTED job and an ON_THE_WAY job, all in **one transaction** | ✅ offer withdrawn → next provider offered; ACCEPTED → `REASSIGNED_BY_ADMIN` + replacement (same customer, still exactly 1 active request); ON_THE_WAY → **intervention OPEN, not cancelled**; 4 audit entries |
| 39 | Suspended provider tries to accept | ✅ refused (`PROVIDER_NOT_ACTIVE`) |
| 40 | Second replacement for the same request | ✅ refused |
| 41 | Intervention `OPEN` without a reason | ✅ refused |
| 42 | Support resolves the intervention by reassigning | ✅ old job `REASSIGNED_BY_ADMIN`, intervention `RESOLVED`, provider's active jobs back to 0 |
| 43 | Admin history entry without the admin's id | ✅ refused |
| 44 | Suspend a customer with a PENDING request | ✅ `CANCELLED_BY_ADMIN`, no open offers left |
| 45 | **Race, suspension first:** provider taps Accept 1 s later | ✅ accept refused (`OFFER_NO_LONGER_AVAILABLE`); request went to the next provider |
| 46 | **Race, accept first:** admin suspends 1 s later | ✅ suspension **waited**, then moved the accepted job to a replacement request |
| 47 | Derived statistics after all of the above | ✅ 0 mismatches |

All 37 earlier database tests were re-run on the updated schema: ✅ all pass.

---

## 10. Decisions (approved 2026-12-09)

| # | Decision | How it's applied |
|---|---|---|
| SM-1 | Suspension prevents further activity; never leaves a customer silently without help | §3.2; three distinct close reasons; interventions; atomic, race-tested |
| SM-2 | "Only my chosen provider" = maximum 1 attempt | §5 |
| SM-3 | No backward moves; corrections only through audited support (S4) | §2.1, §3.2, model check |
| SM-4 | Only the provider completes a job (support may close one, audited). Customer confirmation is in the backlog | R12, S2 |
| SM-5 | Availability off stops new offers; an open offer runs its normal course | §5 |
