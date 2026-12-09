# AutoRescue — Request and Offer State Machines

| | |
|---|---|
| **Document** | `docs/04-request-state-machine.md` |
| **Version** | 0.1, **draft for review** |
| **Date** | 2026-12-09 |
| **Consistent with** | SRS v1.0.3 (BR-03…14, FR-ASSIST-*) · activity diagram AD-06/07 · sequence diagrams SD-05…09 v1.1 · architecture v1.2 (ADR-06) · database v1.0 · API v1.0 |
| **Validated** | The transition tables were written as a machine-readable model and checked automatically against the database `CHECK` lists, the API enums and the approved diagrams (§9) |

> **What is a state machine?** An assistance request is always in exactly one **state** (for example `PENDING` or `ARRIVED`). A **transition** is a move from one state to another (for example `ARRIVED` → `IN_PROGRESS`). The state machine is the complete list of allowed moves: who may make each one, what must be true first (**guards**), and what happens as a result (**effects**). **Anything not in the list is refused.** This one table drives the backend code (ADR-06), the tests in M9, and the buttons the app shows: a button appears only if its transition is allowed.

There are **two linked state machines**:
- the **request** (the customer's breakdown, 9 states);
- the **attempt** (one offer to one provider, 5 states). A request has one or more attempts, one at a time.

---

## 1. States

### 1.1 Request states

| State | Meaning | Active? | Final? | Who is waiting for whom |
|---|---|---|---|---|
| `PENDING` | Looking for a provider: one offer open at a time | ✅ | | Customer waits for the current provider (≤ 2 min each, ≤ 15 min total) |
| `ACCEPTED` | A provider took the job | ✅ | | Customer waits for the provider to set off |
| `ON_THE_WAY` | Provider travelling | ✅ | | Customer waits |
| `ARRIVED` | Provider at the vehicle | ✅ | | Work about to start |
| `IN_PROGRESS` | Work under way (roadside or at the workshop) | ✅ | | — |
| `COMPLETED` | Job done | | ✅ | Customer may review (BR-11) |
| `REJECTED` | No provider could take it, before the deadline (BR-05) | | ✅ | Customer shown alternatives |
| `EXPIRED` | 15 minutes passed without acceptance (BR-04) | | ✅ | Customer shown alternatives |
| `CANCELLED` | Cancelled by the customer, the provider, or (proposed SM-1) an admin | | ✅ | — |

"Active" states count for **one active request per customer** (BR-09). `ACCEPTED`…`IN_PROGRESS` also count towards the **provider's capacity** (BR-14).

### 1.2 Attempt (offer) states

| State | Meaning | Final? | Counts for the provider's reliability? |
|---|---|---|---|
| `OFFERED` | Waiting for this provider's answer (countdown running) | | — |
| `ACCEPTED` | Provider accepted | ✅ | ✅ accepted |
| `REJECTED` | Provider declined | ✅ | ✅ rejected |
| `TIMED_OUT` | No answer within the deadline | ✅ | ✅ timed out |
| `WITHDRAWN` | Ended for a reason **not** the provider's fault: the request was cancelled or expired, the provider was suspended, or the provider was at capacity | ✅ | ❌ not counted |

---

## 2. Diagrams

### 2.1 Request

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
  IN_PROGRESS --> COMPLETED: R12 provider
  ACCEPTED --> CANCELLED: R13 customer / R14 provider (reason)
  ON_THE_WAY --> CANCELLED: R15 customer / R16 provider (reason)
  ARRIVED --> CANCELLED: R18 admin only (proposed SM-1)
  IN_PROGRESS --> CANCELLED: R18 admin only (proposed SM-1)
  COMPLETED --> [*]
  REJECTED --> [*]
  EXPIRED --> [*]
  CANCELLED --> [*]
```

### 2.2 Attempt

```mermaid
stateDiagram-v2
  [*] --> OFFERED: A1 created by R1 or R2
  OFFERED --> ACCEPTED: A2 provider accepts in time, capacity free
  OFFERED --> REJECTED: A3 provider declines
  OFFERED --> TIMED_OUT: A4 deadline passed
  OFFERED --> WITHDRAWN: A5 cancelled, expired, suspended or at capacity
  ACCEPTED --> [*]
  REJECTED --> [*]
  TIMED_OUT --> [*]
  WITHDRAWN --> [*]
```

---

## 3. Request transition table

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
| **R17** ⚠️ SM-1 | PENDING | **CANCELLED** | Admin (suspends the customer) | admin website: suspend account | customer suspended | open attempt WITHDRAWN (REQUEST_CANCELLED) | CANCELLED_BY_ADMIN | ACCOUNT_SUSPENDED | provider: OFFER_WITHDRAWN |
| **R18** ⚠️ SM-1 | ACCEPTED/ON_THE_WAY/ARRIVED/IN_PROGRESS | **CANCELLED** | Admin (suspends the customer or the assigned provider) | admin website: suspend account | account suspended | closed_at; active_jobs−1 | CANCELLED_BY_ADMIN | ACCOUNT_SUSPENDED | the other party: REQUEST_CANCELLED (customer gets alternatives) |

**R2 is not a status change** (the request stays `PENDING`), so it writes no history row. The attempts table records it.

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
if now >= request.expires_at        → R6  EXPIRED
else if attempt_count >= max_attempts → R5  REJECTED (MAX_ATTEMPTS)
else find best eligible provider now, excluding all already tried
     found     → R2  new attempt OFFERED (A1, AUTO_NEXT), deadline = min(now + 2 min, expires_at)
     not found → R4  REJECTED (NO_ELIGIBLE_PROVIDER)
```

If the attempt was withdrawn **because the request itself ended** (R6 expired, R7/R17 cancelled), offer-next does **not** run.

**`autoFallback = false`** (the customer wants only their chosen provider) is stored as `max_attempts = 1` at creation (decision SM-2). If that provider declines or times out, R5 closes the request as `REJECTED` (`MAX_ATTEMPTS`) and the customer sees the alternatives.

---

## 6. Error mapping

| Situation | Response |
|---|---|
| Transition not in the table (e.g. `ACCEPTED` → `COMPLETED`, or anything from a final state) | `409 ILLEGAL_TRANSITION` (+ `currentStatus`) |
| Customer or provider cancels at `ARRIVED`/`IN_PROGRESS`, or after the request closed | `409 CANCEL_NOT_ALLOWED` |
| Accept or reject arrives after timeout or withdrawal, or from a provider without the offer | `409 OFFER_NO_LONGER_AVAILABLE` |
| Accept would exceed capacity | `409 PROVIDER_AT_CAPACITY` → A5 + offer-next |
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

---

## 9. Validation results

The transition tables were written as a small machine-readable model and checked automatically:

| Check | Result |
|---|---|
| Request states = database `CHECK` list = API `RequestStatus` enum | ✅ identical (9) |
| Attempt states = database `CHECK` list = API `AttemptStatus` enum | ✅ identical (5) |
| Every state reachable from `PENDING` | ✅ |
| Final states have no way out; every active state has a way out | ✅ |
| Customer and provider cancellation only before arrival (FR-ASSIST-11) | ✅ |
| Approved transitions = the approved diagrams (plan §5, AD-06/07, SD-05…08) | ✅ same 12 moves |
| Close reasons used = database and API lists | ✅, except `CANCELLED_BY_ADMIN`, which only exists if **SM-1** is approved (then: one new database migration line and one API enum value) |
| Illegal combinations the backend must refuse | 67 (tested by SM-T17) |

---

## 10. Decisions for your review

| # | Question | Recommendation |
|---|---|---|
| **SM-1** | **What happens to requests when an admin suspends an account?** BR-13 only covers open offers. Proposal: suspending a **customer** cancels their pending or active request (R17/R18). Suspending a **provider** withdraws their open offers (A5, then the request goes to the next provider) **and** cancels their accepted jobs (R18), and each affected customer is told immediately and shown alternatives. Needs a new close reason, `CANCELLED_BY_ADMIN` (database + API change). | **Accept.** A suspended provider (possible fraud) shouldn't keep driving to a customer, and a stranded customer must know straight away |
| **SM-2** | `autoFallback = false` is stored as `max_attempts = 1` | **Accept** (no new database field or state) |
| **SM-3** | **No backward steps** (e.g. `ARRIVED` → `ON_THE_WAY`) in the MVP. A mistaken tap is handled by support | **Accept.** Keeps the history honest and simple |
| **SM-4** | Only the **provider** marks a job `COMPLETED`. The customer confirms indirectly by reviewing; disputes go to support | **Accept** for the MVP (customer confirmation is in the backlog) |
| **SM-5** | A provider switching "accepting requests" **off** does **not** withdraw an offer already open to them. They can still answer, and it times out within 2 minutes otherwise | **Accept.** Avoids another withdrawal reason; the delay is short |
