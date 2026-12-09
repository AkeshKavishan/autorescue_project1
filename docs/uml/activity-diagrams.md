# AutoRescue — Activity Diagrams

| | |
|---|---|
| **Document** | `docs/uml/activity-diagrams.md` |
| **Version** | **1.0, approved** 2026-12-09 |
| **Date** | 2026-12-08 |
| **Based on** | `docs/01-srs.md` v1.0, `docs/uml/use-cases.md` v1.0 |

> **What is an activity diagram?** It's a flowchart of one process, from start to finish: every step, every decision (diamond shapes), and every possible ending. Use cases say *what* a user achieves. Activity diagrams show *the exact path*, including the unhappy ones (no network, nothing found, timeouts). These paths become the logic in the backend services and the screens in the app, and each branch becomes at least one test case.

**Notation.** `((Start))` and `(((End)))` circles mark the beginning and the endings. Diamonds `{…?}` are decisions. Boxes grouped under a heading (a **swimlane**) show **who** does each step: the person, the app, the backend, or the scheduler. Labels like `FR-…` or `BR-…` point to the SRS requirement or business rule behind a step.

| ID | Activity | Use cases | Release |
|---|---|---|---|
| AD-01 | Register and log in | UC-05, UC-06 | A |
| AD-02 | Reset forgotten password | UC-07 | B |
| AD-03 | Search for nearby providers | UC-01, UC-02, UC-03 | A |
| AD-04 | Provider onboarding and verification | UC-20…25, UC-31 | A |
| AD-05 | Create an emergency assistance request | UC-10 | B |
| AD-06 | Offer handling, timeout and automatic fallback | UC-26, UC-40, UC-41 | B |
| AD-07 | Job progress, cancellation and review | UC-11, UC-12, UC-13, UC-27, UC-28 | B |
| AD-08 | Delete account | UC-16 | B |

---

## AD-01 Register and log in

```mermaid
flowchart TD
  S((Start)) --> A1[User opens Register]
  subgraph APP["Mobile app"]
    A1 --> A2[Choose role: Customer or Provider]
    A2 --> A3[Enter name, email, phone, password]
    A3 --> A4[Tick 'I am 18 or older' and accept terms<br/>FR-AUTH-10]
    A4 --> A5{Form valid on device?}
    A5 -- No --> A6[Show field errors] --> A3
  end
  subgraph API["Backend"]
    B1{Rate limit OK?<br/>NFR-SEC-05}
    B2{Server validation OK?<br/>password rules FR-AUTH-03}
    B3{Email already used?<br/>case-insensitive FR-AUTH-02}
    B4[Hash password, store user<br/>role, terms version, acceptance time]
    B5[Issue access + refresh tokens]
  end
  A5 -- Yes --> B1
  B1 -- No --> X1[429: 'Too many attempts, try later'] --> E1(((End)))
  B1 -- Yes --> B2
  B2 -- No --> X2[400: show field errors] --> A3
  B2 -- Yes --> B3
  B3 -- Yes --> X3[409: 'Email already registered'<br/>offer Log in] --> E1
  B3 -- No --> B4 --> B5
  B5 --> R{Role?}
  R -- Customer --> C1[Open Home] --> E2(((Registered and logged in)))
  R -- Provider --> P1[Open 'Create business profile'<br/>see AD-04] --> E2
```

**Log in** follows the same pattern: rate limit → check email and password → refuse if the account is suspended or deleted (FR-AUTH-07) → issue tokens → open Home for the role. A wrong email and a wrong password get the **same** message, "Email or password is incorrect", so nobody can probe which emails exist.

---

## AD-02 Reset forgotten password (MVP-B)

```mermaid
flowchart TD
  S((Start)) --> A1[User taps 'Forgot password' and enters email]
  A1 --> B1{Rate limit OK?}
  B1 -- No --> X1[429: try later] --> E((End))
  B1 -- Yes --> B2{Active account with this email?}
  B2 -- Yes --> B3[Create single-use token valid 30 min<br/>store only its hash] --> B4[Send reset email via email service]
  B2 -- No --> B5[Do nothing]
  B4 --> M[Always answer: 'If this email is registered,<br/>a reset link has been sent' FR-AUTH-08]
  B5 --> M
  M --> U1[User opens link, enters new password]
  U1 --> B6{Token valid, unused, not expired?}
  B6 -- No --> X2[Show 'Link expired or already used'<br/>offer to request a new one] --> E
  B6 -- Yes --> B7{New password meets rules?}
  B7 -- No --> U1
  B7 -- Yes --> B8[Save new password hash<br/>mark token used<br/>revoke all refresh tokens of this user]
  B8 --> E2(((Password changed: log in again)))
```

Revoking every refresh token logs the account out on all devices. That's a safety measure in case someone else had access.

---

## AD-03 Search for nearby providers (visitor or customer)

```mermaid
flowchart TD
  S((Start)) --> A1[Tap 'Find a garage']
  A1 --> L{Logged in with saved vehicles?}
  L -- Yes --> A2[Pick saved vehicle<br/>or category + fuel type]
  L -- No --> A3[Pick category + fuel type]
  A2 --> A4[Pick service]
  A3 --> A4
  A4 --> P{Location permission granted?}
  P -- Not asked yet --> P1[Ask permission now<br/>foreground only NFR-PRIV-01] --> P
  P -- Denied --> M1[Show map: user places a pin]
  P -- Granted --> G{GPS fix within ~10 s?}
  G -- No --> M1
  G -- Yes --> Q[Send search: location, vehicle,<br/>service, radius 15 km]
  M1 --> Q
  Q --> N{Network OK?}
  N -- No --> X1[Show 'No connection' + Retry<br/>keep choices NFR-REL-03] --> Q
  N -- Yes --> B1[Backend: filter approved, not suspended,<br/>offers service, supports vehicle,<br/>inside both radii FR-DISC-03]
  B1 --> B2[Rank: 0.55 distance + 0.30 rating<br/>+ 0.15 reliability BR-01]
  B2 --> F{Any results?}
  F -- No --> X2[Show 'No providers found'<br/>Widen radius up to 50 km / Change service<br/>FR-DISC-08]
  X2 -- Widen or change --> Q
  X2 -- Give up --> E1(((End)))
  F -- Yes --> R[Show list + map<br/>distance, rating, open now,<br/>phone, why matched FR-DISC-06]
  R --> D{User action}
  D -- Change sort --> R
  D -- Tap Call --> C1[Open phone dialler] --> E2(((End)))
  D -- Open details --> V[Provider details<br/>services, vehicles, hours, reviews]
  V --> D2{User action}
  D2 -- Call --> C1
  D2 -- Directions --> C2[Open phone's maps app] --> E2
  D2 -- Back --> R
```

No ETA is calculated or shown anywhere in this flow (FR-DISC-09).

---

## AD-04 Provider onboarding and verification

```mermaid
flowchart TD
  S((Start)) --> P1
  subgraph PRO["Provider (app)"]
    P1[Create business profile:<br/>name, type, phone, address,<br/>map location, service radius]
    P2[Choose services]
    P3[Set vehicle compatibility:<br/>category + fuel type pairs]
    P4[Set weekly hours]
    P5[Upload documents<br/>PDF/JPG/PNG, max 5 MB]
    P6[Submit for review]
    P7[Edit profile while pending<br/>FR-PROV-10]
    P8[Fix issues and resubmit]
    P1 --> P2 --> P3 --> P4 --> P5 --> P6
  end
  subgraph SYS["Backend"]
    B1{All required fields<br/>and at least 1 document?}
    B2[Status = PENDING<br/>hidden from discovery FR-PROV-08]
  end
  subgraph ADM["Admin (web)"]
    A1[Open verification queue<br/>oldest first]
    A2[Review latest profile, map pin,<br/>services and documents]
    A3{Decision}
    A4[Approve]
    A5[Reject with reason]
  end
  P6 --> B1
  B1 -- No --> X1[Show what's missing] --> P1
  B1 -- Yes --> B2
  B2 --> A1
  B2 -.-> P7
  P7 -.-> B2
  A1 --> A2 --> A3
  A3 -- Approve --> A4 --> B3[Status = APPROVED<br/>audit log + notify provider]
  A3 -- Reject --> A5 --> B4[Status = REJECTED<br/>audit log + notify provider with reason]
  B4 --> P8 --> B2
  B3 --> T[Provider appears in matching searches]
  T --> E(((Verified provider)))
```

After approval, the provider manages availability (UC-23) at any time. Suspension by an admin removes them from discovery **immediately** and withdraws any open offer (BR-13).

---

## AD-05 Create an emergency assistance request (customer)

```mermaid
flowchart TD
  S((Start)) --> A0[Tap 'Emergency assistance']
  A0 --> SG[Show safety guidance<br/>accident with injuries: call 119 / 1990 first<br/>FR-ASSIST-16]
  SG --> LG{Logged in?}
  LG -- No --> LI[Log in or register<br/>then return here FR-DISC-10] --> LG
  LG -- Yes --> AR{Already has an active request?<br/>BR-09}
  AR -- Yes --> OPEN[Open that request's status screen] --> E0(((End)))
  AR -- No --> V{How many saved vehicles?}
  V -- None --> NV[Add vehicle quickly<br/>category, fuel, brand, year] --> PR
  V -- One --> PR[Pick problem type<br/>vehicle pre-selected]
  V -- Several --> PV[Pick vehicle] --> PR
  PR --> LOC[Get location, confirm pin<br/>optional note + description]
  LOC --> SR[Backend: emergency search<br/>also accepting requests + open now BR-02]
  SR --> F{Any matching providers?}
  F -- No --> NM[No request created.<br/>Offer: widen radius, call a provider<br/>from discovery, emergency numbers] --> E1(((End)))
  F -- Yes --> PK[Pick a provider from ranked list]
  PK --> SUM[Summary + notice:<br/>'If they don't respond in 2 min,<br/>we'll contact the next best match' FR-ASSIST-02]
  SUM --> SEND[Tap 'Send request'<br/>app adds Idempotency-Key]
  SEND --> B1{Backend checks}
  B1 -- Same key seen before --> DUP[Return the existing request<br/>no duplicate FR-ASSIST-13] --> ST
  B1 -- Active request exists --> X1[409 ACTIVE_REQUEST_EXISTS] --> OPEN
  B1 -- Provider no longer eligible --> X2[422 PROVIDER_NOT_ACCEPTING<br/>refresh list] --> PK
  B1 -- OK --> CR[Create request: PENDING, expiry now + 15 min<br/>Create attempt #1: OFFERED, timeout now + 2 min<br/>Write status history]
  CR --> NT[Notify the provider: push + in-app]
  NT --> ST[Show status screen with countdown<br/>poll every ~10 s FR-ASSIST-10]
  ST --> E2(((Request sent: continue in AD-06)))
```

---

## AD-06 Offer handling, timeout and automatic fallback

This is the core of MVP-B. The same **"offer next"** routine (shaded) runs after a rejection **and** after a timeout.

```mermaid
flowchart TD
  S((Attempt OFFERED<br/>to provider N)) --> W{What happens first?}

  W -- Provider taps Accept --> AC{Attempt still OFFERED<br/>and before its deadline?}
  AC -- No --> LATE[409: 'This request is no longer available'<br/>BR-08] --> EL(((End for this provider)))
  AC -- Yes --> ACC[In one transaction:<br/>attempt ACCEPTED, request ACCEPTED,<br/>assign provider, history]
  ACC --> REV[Reveal exact location + phone numbers<br/>to both sides BR-10]
  REV --> NC[Notify customer 'Accepted'] --> EA(((Continue in AD-07)))

  W -- Provider taps Reject --> RJ[Attempt REJECTED<br/>optional reason] --> NEXT
  W -- Deadline passes<br/>scheduler, within 15 s --> TO[Attempt TIMED_OUT<br/>notify provider 'offer withdrawn'] --> NEXT
  W -- Customer cancels --> CC[Attempt WITHDRAWN<br/>request CANCELLED<br/>notify provider] --> ECX(((Cancelled)))

  subgraph NEXTR["Offer next (BR-03 to BR-07)"]
    NEXT{Request expiry<br/>15 min passed?}
    NEXT -- Yes --> EXP[Request EXPIRED<br/>BR-04]
    NEXT -- No --> MAX{Attempts reached<br/>max 5?}
    MAX -- Yes --> RJM[Request REJECTED<br/>close_reason MAX_ATTEMPTS]
    MAX -- No --> RS[Re-run matching now,<br/>excluding every provider already tried]
    RS --> FND{Candidate found?}
    FND -- No --> RJN[Request REJECTED<br/>close_reason NO_ELIGIBLE_PROVIDER]
    FND -- Yes --> NA[New attempt N+1: OFFERED, AUTO_NEXT<br/>deadline = min of now + 2 min, request expiry]
  end

  NA --> NP[Notify new provider<br/>tell customer 'Contacting another provider, N+1 of up to 5']
  NP --> S
  EXP --> ALT[Notify customer with alternatives:<br/>call a provider, widen radius, try again<br/>FR-ASSIST-14]
  RJM --> ALT
  RJN --> ALT
  ALT --> EN(((Request closed)))
```

**Request expiry while an offer is open:** if the 15-minute request expiry arrives while an attempt is still `OFFERED`, the scheduler marks that attempt `WITHDRAWN` (not `TIMED_OUT`), sets the request to `EXPIRED`, and notifies both sides (UC-41). Because each attempt's deadline is capped at the request expiry, the two always line up.

---

## AD-07 Job progress, cancellation and review

```mermaid
flowchart TD
  S((Request ACCEPTED)) --> T{Job type}
  T -- Roadside --> OW[Provider: 'On the way'] --> AR[Provider: 'Arrived'] --> IP[Provider: 'In progress']
  T -- Workshop<br/>customer brings vehicle --> IP
  IP --> CP[Provider: 'Completed']
  CP --> RV{Customer leaves a review?}
  RV -- Later or never --> E1(((Done)))
  RV -- Yes --> RW[1–5 stars + optional comment<br/>once per request BR-11]
  RW --> AG[Update provider rating average and count]
  AG --> E1

  S -. "cancel (before arrival)" .-> CX{Who cancels?}
  OW -. cancel .-> CX
  CX -- Customer --> CR1[Reason required after acceptance<br/>FR-ASSIST-11]
  CX -- Provider --> CR2[Reason required]
  CR1 --> CAN[Request CANCELLED<br/>history + notify the other side]
  CR2 --> CAN
  CAN --> E2(((Cancelled)))
```

**Cancellation window:** a job can be cancelled while it is `ACCEPTED` or `ON_THE_WAY`. Once the provider has **arrived**, it can't be cancelled in the app, which matches the state machine in the plan (Section 5). Problems after arrival go to support.

Every status change writes a history row (who, when, from → to, reason) and sends a notification (UC-42). Only **legal** transitions are accepted; the backend refuses anything else, such as a jump from `ACCEPTED` straight to `COMPLETED`. The full transition table is in the state-machine document (M1 step 8).

---

## AD-08 Delete account (MVP-B)

```mermaid
flowchart TD
  S((Start)) --> W{Where?}
  W -- In the app --> A1[Settings → Delete account]
  W -- Web page<br/>Google Play requirement --> A2[Log in on the deletion web page]
  A1 --> C1[Explain what is deleted and what is kept<br/>ask to type password to confirm]
  A2 --> C1
  C1 --> AC{Active request or job?}
  AC -- Yes --> X1[Block: 'Finish or cancel your active request first'] --> E0(((End)))
  AC -- No --> D1[Anonymise personal data: name, email, phone<br/>delete vehicles' personal fields, tokens, device tokens<br/>FR-USER-04]
  D1 --> PRV{Provider account?}
  PRV -- Yes --> D2[Hide provider from discovery<br/>delete verification documents<br/>keep anonymised job history and reviews]
  PRV -- No --> D3[Keep anonymised request history and reviews]
  D2 --> D4[Revoke all sessions, record deletion time]
  D3 --> D4
  D4 --> E1(((Account deleted)))
```

---

## Review outcome (2026-12-09)

All four points below were approved by the product owner.


1. **AD-01:** a provider goes straight to "Create business profile" after registering. Agree?
2. **AD-05:** a customer with **no saved vehicle** can add one quickly inside the emergency flow, instead of being sent away. This adds taps, but only for first-time users.
3. **AD-07:** cancellation is possible only **before the provider arrives** (`ACCEPTED` or `ON_THE_WAY`), matching the plan's state machine. After arrival, issues go to support.
4. **AD-08:** deletion is **blocked while a request or job is active**, so a provider can't vanish in the middle of a rescue.

**Next (M1 step 4):** sequence diagrams for login and token refresh, provider search, creating a request, accepting an offer, and the scheduler's timeout and fallback.
