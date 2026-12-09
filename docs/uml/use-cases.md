# AutoRescue — Use-Case Model

| | |
|---|---|
| **Document** | `docs/uml/use-cases.md` |
| **Version** | **1.0, approved** 2026-12-08 |
| **Date** | 2026-12-08 |
| **Based on** | `docs/01-srs.md` v1.0 |

> **What is a use case?** A use case describes one goal a person (or another system) achieves with AutoRescue, such as "find a garage" or "accept an offer". An **actor** is whoever pursues that goal. The diagrams show *who can do what*. The tables and specifications below describe *how* it happens, step by step. Every use case links back to SRS requirements, so nothing is built that wasn't required, and nothing required is forgotten.

**How to read the diagrams.** Rectangles on the left are **actors**. Rounded boxes are **use cases**, grouped inside the AutoRescue system boundary. A solid line means "this actor performs this use case". Dashed arrows show relationships between use cases:
- **«include»**: the first use case *always* contains the second (for example, requesting assistance always includes finding matching providers).
- **«extend»**: the second use case *optionally* adds to the first (for example, calling a provider is an optional step while viewing their details).

Mermaid has no dedicated use-case diagram type, so these use flowcharts that follow UML use-case conventions.

---

## 1. Actors

| Actor | Type | Description | Inherits from |
|---|---|---|---|
| **Visitor** | Primary, human | Anyone using the app without logging in (SRS Q2) | — |
| **Customer** | Primary, human | Logged-in vehicle owner (role CUSTOMER) | Visitor: a customer can do everything a visitor can |
| **Provider** | Primary, human | Logged-in garage, mechanic, towing, battery, tyre or other business (role PROVIDER) | — |
| **Admin** | Primary, human | AutoRescue staff using the admin website (role ADMIN) | — |
| **Scheduler** | Primary, system | The backend's internal timer. It acts on deadlines: offer timeouts, request expiry, data retention | — |
| **Push service (FCM)** | Secondary, external | Delivers push notifications to phones | — |
| **Email service** | Secondary, external | Delivers password-reset emails | — |
| **Phone (dialler and maps app)** | Secondary, external | Places calls and shows directions when the app hands over to it | — |

```mermaid
flowchart LR
  VIS["Visitor<br/>(not logged in)"]
  CUS["Customer"]
  PRO["Provider"]
  ADM["Admin"]
  SCH["Scheduler<br/>(system timer)"]
  CUS -- "is a kind of" --> VIS
```

Accounts have exactly one role (D4), so Customer, Provider and Admin are separate actors. A provider who needs help themselves uses a separate customer account.

---

## 2. Overview: system context

```mermaid
flowchart LR
  VIS["Visitor"]
  CUS["Customer"]
  PRO["Provider"]
  ADM["Admin"]
  SCH["Scheduler"]

  subgraph SYS["AutoRescue system"]
    direction TB
    P1(["Account & profile"])
    P2(["Garage discovery"])
    P3(["Vehicles"])
    P4(["Emergency assistance"])
    P5(["Provider business management"])
    P6(["Offers & jobs"])
    P7(["Reviews & notifications"])
    P8(["Administration"])
    P9(["Deadlines & data retention"])
  end

  FCM["Push service (FCM)"]
  MAIL["Email service"]
  PHONE["Phone dialler / maps app"]

  VIS --- P1
  VIS --- P2
  CUS --- P3
  CUS --- P4
  CUS --- P7
  PRO --- P1
  PRO --- P5
  PRO --- P6
  PRO --- P7
  ADM --- P8
  SCH --- P9
  P7 --- FCM
  P1 --- MAIL
  P2 --- PHONE
```

---

## 3. Use-case diagrams

### 3.1 Visitor and customer: account and discovery (MVP-A)

```mermaid
flowchart LR
  VIS["Visitor"]
  CUS["Customer"]
  CUS -- "is a kind of" --> VIS

  subgraph SYS["AutoRescue: account & discovery"]
    direction TB
    UC01(["UC-01 Search nearby providers"])
    UC02(["UC-02 View provider details"])
    UC03(["UC-03 Call provider"])
    UC04(["UC-04 Get directions"])
    UC05(["UC-05 Register account"])
    UC06(["UC-06 Log in / log out"])
    UC07(["UC-07 Reset forgotten password"])
    UC08(["UC-08 Manage profile"])
    UC09(["UC-09 Manage vehicles"])
    UCLOC(["Provide location<br/>(GPS or map pin)"])
  end

  PHONE["Phone dialler / maps app"]
  MAIL["Email service"]

  VIS --- UC01
  VIS --- UC02
  VIS --- UC05
  VIS --- UC06
  VIS --- UC07
  CUS --- UC08
  CUS --- UC09

  UC01 -. "«include»" .-> UCLOC
  UC03 -. "«extend»" .-> UC01
  UC03 -. "«extend»" .-> UC02
  UC04 -. "«extend»" .-> UC02
  UC03 --- PHONE
  UC04 --- PHONE
  UC07 --- MAIL
```

### 3.2 Customer: emergency assistance (MVP-B)

```mermaid
flowchart LR
  CUS["Customer"]

  subgraph SYS["AutoRescue: emergency assistance"]
    direction TB
    UC10(["UC-10 Request emergency assistance"])
    UC01(["UC-01 Search nearby providers"])
    UCLOC(["Provide location<br/>(GPS or map pin)"])
    UCSAFE(["Show safety guidance"])
    UCLOGIN(["UC-06 Log in"])
    UC11(["UC-11 Track request status"])
    UC12(["UC-12 Cancel request"])
    UC13(["UC-13 Review completed service"])
    UC14(["UC-14 View request history"])
    UC15(["UC-15 View notifications"])
    UC16(["UC-16 Delete account"])
  end

  CUS --- UC10
  CUS --- UC11
  CUS --- UC12
  CUS --- UC13
  CUS --- UC14
  CUS --- UC15
  CUS --- UC16

  UC10 -. "«include»" .-> UC01
  UC10 -. "«include»" .-> UCLOC
  UC10 -. "«include»" .-> UCSAFE
  UCLOGIN -. "«extend»<br/>if not logged in" .-> UC10
  UC12 -. "«extend»" .-> UC11
  UC13 -. "«extend»<br/>after COMPLETED" .-> UC11
```

### 3.3 Provider (MVP-A and MVP-B)

```mermaid
flowchart LR
  PRO["Provider"]

  subgraph SYS["AutoRescue: provider"]
    direction TB
    UC20(["UC-20 Create business profile"])
    UC21(["UC-21 Manage services &<br/>vehicle compatibility"])
    UC22(["UC-22 Manage operating hours"])
    UC23(["UC-23 Set availability<br/>(accepting requests on/off)"])
    UC24(["UC-24 Submit verification documents"])
    UC25(["UC-25 View verification status"])
    UC26(["UC-26 Respond to assistance offer<br/>(accept / reject)"])
    UC27(["UC-27 Update job status"])
    UC28(["UC-28 Cancel accepted job"])
    UC29(["UC-29 View job history"])
    UC15(["UC-15 View notifications"])
    UC16(["UC-16 Delete account"])
    UC08(["UC-08 Manage profile"])
  end

  FCM["Push service (FCM)"]
  PHONE["Phone dialler / maps app"]

  PRO --- UC20
  PRO --- UC21
  PRO --- UC22
  PRO --- UC23
  PRO --- UC24
  PRO --- UC25
  PRO --- UC26
  PRO --- UC27
  PRO --- UC28
  PRO --- UC29
  PRO --- UC15
  PRO --- UC16
  PRO --- UC08

  UC20 -. "«include»" .-> UC24
  UC28 -. "«extend»" .-> UC27
  FCM --- UC26
  UC27 --- PHONE
```

### 3.4 Admin (web)

```mermaid
flowchart LR
  ADM["Admin"]

  subgraph SYS["AutoRescue: admin website"]
    direction TB
    UC30(["UC-30 Admin log in"])
    UC31(["UC-31 Verify provider<br/>(approve / reject)"])
    UC32(["UC-32 Suspend / reactivate account"])
    UC33(["UC-33 Manage catalogue"])
    UC34(["UC-34 Monitor assistance requests"])
    UC35(["UC-35 Moderate reviews"])
    UC36(["UC-36 View platform statistics"])
    UCAUD(["Record audit log entry"])
  end

  ADM --- UC30
  ADM --- UC31
  ADM --- UC32
  ADM --- UC33
  ADM --- UC34
  ADM --- UC35
  ADM --- UC36

  UC31 -. "«include»" .-> UCAUD
  UC32 -. "«include»" .-> UCAUD
  UC33 -. "«include»" .-> UCAUD
  UC35 -. "«include»" .-> UCAUD
```

### 3.5 Scheduler (system timer)

```mermaid
flowchart LR
  SCH["Scheduler<br/>(every ~10 s / daily)"]

  subgraph SYS["AutoRescue: automatic processes"]
    direction TB
    UC40(["UC-40 Time out offer and<br/>offer to next provider"])
    UC41(["UC-41 Expire unaccepted request"])
    UC42(["UC-42 Send notification"])
    UC43(["UC-43 Apply data retention"])
  end

  FCM["Push service (FCM)"]

  SCH --- UC40
  SCH --- UC41
  SCH --- UC43
  UC40 -. "«include»" .-> UC42
  UC41 -. "«include»" .-> UC42
  UC42 --- FCM
```

UC-42 is also triggered by people's actions (accept, status update and so on), not only by the scheduler.

---

## 4. Use-case catalogue

| ID | Use case | Primary actor | Release | SRS requirements |
|---|---|---|---|---|
| UC-01 | Search nearby providers | Visitor, Customer | A | FR-DISC-01…06, 08…10, BR-01, BR-02 |
| UC-02 | View provider details | Visitor, Customer | A (reviews B) | FR-DISC-07 |
| UC-03 | Call provider | Visitor, Customer | A | FR-DISC-06, FR-DISC-07 |
| UC-04 | Get directions | Visitor, Customer | A | FR-DISC-07 |
| UC-05 | Register account | Visitor | A | FR-AUTH-01…03, 06, 10 |
| UC-06 | Log in / log out | Visitor, Customer, Provider | A | FR-AUTH-04, 05, 07, 11 |
| UC-07 | Reset forgotten password | Visitor | B | FR-AUTH-08 |
| UC-08 | Manage profile | Customer, Provider | A | FR-USER-01, 02 |
| UC-09 | Manage vehicles | Customer | A | FR-VEH-01…04 |
| UC-10 | Request emergency assistance | Customer | B | FR-ASSIST-01…03, 12…13, 16, FR-DISC-10 |
| UC-11 | Track request status | Customer | B | FR-ASSIST-08, 10 |
| UC-12 | Cancel request | Customer | B | FR-ASSIST-11 |
| UC-13 | Review completed service | Customer | B | FR-REV-01, 02, BR-11 |
| UC-14 | View request history | Customer | B | FR-ASSIST-15 |
| UC-15 | View notifications | Customer, Provider | B | FR-NOTIF-02 |
| UC-16 | Delete account | Customer, Provider | B | FR-USER-03, 04 |
| UC-20 | Create business profile | Provider | A | FR-PROV-01, 10 |
| UC-21 | Manage services & vehicle compatibility | Provider | A | FR-PROV-02, 03 |
| UC-22 | Manage operating hours | Provider | A | FR-PROV-04 |
| UC-23 | Set availability | Provider | A | FR-PROV-05 |
| UC-24 | Submit verification documents | Provider | A | FR-PROV-06 |
| UC-25 | View verification status | Provider | A | FR-PROV-07 |
| UC-26 | Respond to assistance offer | Provider | B | FR-ASSIST-04…06, BR-08, BR-10 |
| UC-27 | Update job status | Provider | B | FR-ASSIST-09 |
| UC-28 | Cancel accepted job | Provider | B | FR-ASSIST-11 |
| UC-29 | View job history | Provider | B | FR-ASSIST-15 |
| UC-30 | Admin log in | Admin | A | FR-ADMIN-01 |
| UC-31 | Verify provider | Admin | A | FR-ADMIN-02, FR-PROV-08 |
| UC-32 | Suspend / reactivate account | Admin | A | FR-ADMIN-03, BR-13 |
| UC-33 | Manage catalogue | Admin | A | FR-ADMIN-05, FR-CAT-02, 04, FR-VEH-05 |
| UC-34 | Monitor assistance requests | Admin | B | FR-ADMIN-04 |
| UC-35 | Moderate reviews | Admin | B | FR-REV-03 |
| UC-36 | View platform statistics | Admin | B | FR-ADMIN-07 |
| UC-40 | Time out offer and offer to next provider | Scheduler | B | FR-ASSIST-07, BR-03, 05…07 |
| UC-41 | Expire unaccepted request | Scheduler | B | BR-03, BR-04, FR-ASSIST-14 |
| UC-42 | Send notification | Scheduler / any | B | FR-NOTIF-01…03 |
| UC-43 | Apply data retention | Scheduler | B (M11) | NFR-PRIV-03, SRS 6.2 |

**Coverage check:** every functional requirement marked A or B in SRS v1.0 is covered by at least one use case. The requirements marked L (later) intentionally have none.

---

## 5. Detailed specifications of the key use cases

The five use cases below hold the riskiest logic, so they're fully specified. The others are simple create/read/update/delete screens; their details come from the SRS and the API specification (M1 step 7).

### UC-01 Search nearby providers

| | |
|---|---|
| **Primary actor** | Visitor or Customer |
| **Goal** | Find providers that can actually help with this vehicle and service, near here |
| **Preconditions** | App installed. No login needed |
| **Trigger** | User taps **Find a garage** |
| **Postconditions** | A ranked list and map of matching providers is shown, or a clear "nothing found" message with options |

**Main success scenario**
1. The user chooses a vehicle: a saved vehicle (customers only), or a category + fuel type.
2. The user chooses a service (for example "Tyre repair").
3. The app asks for location permission (first time only) and gets the current location.
4. The app sends the search: location, vehicle, service, radius 15 km.
5. The system finds providers that are approved, not suspended, offer the service, support the vehicle, and are within both radii (FR-DISC-03).
6. The system ranks them (BR-01) and returns the results with distance, rating, open/closed, phone number, and why each matched.
7. The app shows the list and the map. The user can switch the sort to Distance.

**Alternative and exception flows**
- **3a. Permission denied or GPS unavailable:** the app shows a map, the user places a pin, and the flow continues at step 4.
- **5a. Nothing matches:** the app says so and offers **Widen radius** (up to 50 km) and **Change service** (FR-DISC-08).
- **4a. No network:** the app shows "No connection" with **Retry**, keeping the user's choices.
- **4b. Too many searches from one device (rate limit):** the app shows "Please wait a moment and try again".

**Business rules:** BR-01, BR-02 (open-now shown as a label in discovery). **Requirements:** FR-DISC-01…10, NFR-SEC-05.

---

### UC-10 Request emergency assistance

| | |
|---|---|
| **Primary actor** | Customer |
| **Goal** | Get one suitable provider to accept and come to help |
| **Preconditions** | Logged in. No other active request (BR-09) |
| **Trigger** | User taps **Emergency assistance** |
| **Postconditions (success)** | A request exists in status `PENDING`, with attempt #1 `OFFERED` to the chosen provider, a push sent to them, and the customer on the status screen |

**Main success scenario** (6-tap target, NFR-USE-01)
1. The app shows safety guidance and, for accidents with injuries, emergency numbers first (FR-ASSIST-16).
2. The customer picks their vehicle. *(1 tap; skipped automatically if they have only one vehicle)*
3. The customer picks the problem, for example "Flat tyre". *(1 tap)*
4. The app gets the location, and the customer confirms the pin, optionally adding a note and description. *(1 tap)*
5. The system finds matching providers (**includes UC-01**, emergency mode: also accepting requests and open now).
6. The customer picks a provider from the ranked list. *(1 tap)*
7. The app shows a summary and the fallback notice: "If they don't respond within 2 minutes, we'll automatically contact the next best match" (FR-ASSIST-02).
8. The customer taps **Send request**. *(1 tap)* The app sends it with a unique idempotency key.
9. The system creates the request (`PENDING`, expiry 15 min) and attempt #1 (`OFFERED`, timeout 2 min), records the history, and notifies the provider (**includes UC-42**).
10. The app opens the status screen: "Waiting for [Provider] · 1:59 left".

**Alternative and exception flows**
- **0a. Not logged in:** login or registration (**extends**), then return to step 2 with nothing lost (FR-DISC-10).
- **0b. Customer already has an active request:** the app opens that request instead (`409 ACTIVE_REQUEST_EXISTS`).
- **5a. No matching provider:** no request is created. The app offers **Widen radius**, **Call a provider from the discovery list**, and the emergency numbers.
- **8a. Weak signal, send retried:** the same idempotency key returns the same request, so there's no duplicate (FR-ASSIST-13).
- **9a. The chosen provider became unavailable in the meantime** (`422 PROVIDER_NOT_ACCEPTING`): the app refreshes the list and asks the customer to pick again.

**What happens next** is covered by UC-26 (provider responds), UC-40 (timeout and fallback), UC-41 (expiry) and UC-11 (tracking).

---

### UC-26 Respond to assistance offer

| | |
|---|---|
| **Primary actor** | Provider |
| **Goal** | Decide quickly whether to take the job |
| **Preconditions** | Logged in. An attempt is `OFFERED` to this provider and hasn't timed out |
| **Trigger** | Push notification "New assistance request · 3.2 km", or opening **Incoming offers** |
| **Postconditions** | Accept: attempt `ACCEPTED`, request `ACCEPTED`, provider assigned. Reject: attempt `REJECTED`, and the next provider is offered (UC-40 logic) |

**Main success scenario (accept)**
1. The provider opens the offer and sees the vehicle, problem, description, distance and area, but not the exact location or phone (BR-10), plus a countdown.
2. The provider taps **Accept**.
3. In one transaction, the system checks the attempt is still `OFFERED` and within its deadline, marks it `ACCEPTED`, assigns the provider, sets the request to `ACCEPTED`, and records the history.
4. The system notifies the customer (UC-42).
5. The provider now sees the exact location, the customer's name and phone, and a **Directions** button.

**Alternative and exception flows**
- **2a. Provider taps Reject** (optional reason): the attempt becomes `REJECTED` and the system immediately offers the request to the next eligible provider, or ends it as `REJECTED` if none is left (BR-05).
- **3a. Too late:** the offer already timed out or was withdrawn (the customer cancelled or the request expired). The system refuses with `409`, and the app shows "This request is no longer available" (BR-08).
- **3b. Two taps at once / race with the timeout:** only one outcome is recorded. The database's conditional update guarantees a single winner.

---

### UC-40 Time out offer and offer to next provider

| | |
|---|---|
| **Primary actor** | Scheduler |
| **Goal** | Never leave a stranded customer waiting on a provider who doesn't answer |
| **Preconditions** | An attempt is `OFFERED` and its deadline has passed |
| **Trigger** | Scheduler run (every ~10 s, NFR-PERF-03: acted on within 15 s) |
| **Postconditions** | The attempt is `TIMED_OUT`. Then either a new attempt is `OFFERED` to the next provider, or the request ends as `REJECTED` or `EXPIRED` |

**Main success scenario**
1. The scheduler finds and locks due `OFFERED` attempts (`FOR UPDATE SKIP LOCKED`).
2. It marks each as `TIMED_OUT` and tells that provider the offer was withdrawn.
3. If the request's overall expiry has passed, then go to UC-41.
4. If `max-attempts` has been reached, the request becomes `REJECTED` (`close_reason = MAX_ATTEMPTS`), and the customer is notified with alternatives.
5. Otherwise, it re-runs the matching search now, excluding all providers already tried.
6. If a candidate is found, it creates the next attempt (`AUTO_NEXT`, timeout capped at the request expiry), notifies that provider, and tells the customer "Contacting another provider (2 of up to 5)".
7. If no candidate is found, the request becomes `REJECTED` (`close_reason = NO_ELIGIBLE_PROVIDER`), and the customer is notified with alternatives (FR-ASSIST-14).

**The same steps 3–7 run immediately when a provider rejects (UC-26, flow 2a).**

---

### UC-31 Verify provider

| | |
|---|---|
| **Primary actor** | Admin |
| **Goal** | Only genuine, capable businesses appear to customers |
| **Preconditions** | Admin logged in. The provider's status is `PENDING` |
| **Trigger** | Provider appears in the verification queue |
| **Postconditions** | Provider `APPROVED` (visible in discovery) or `REJECTED` (with reason). Audit log entry written. Provider notified |

**Main success scenario**
1. The admin opens the queue, sorted oldest first.
2. The admin views the provider's latest profile, location on a map, services, compatibility, hours and documents. Documents are downloaded through an authenticated admin-only link (NFR-SEC-07).
3. The admin chooses **Approve**.
4. The system sets the status to `APPROVED`, writes the audit log entry, and notifies the provider (UC-42).
5. The provider now appears in matching searches (FR-PROV-08).

**Alternative flows**
- **3a. Reject:** a reason is required. The status becomes `REJECTED`, and the provider sees the reason, can edit, and resubmit (back to `PENDING`).
- **2a. The provider edited the profile during review:** the admin always sees the latest version (FR-PROV-10).

---

## 6. Review outcome (2026-12-08)

Approved by the product owner, including the points below.


1. **Actors:** is anything missing? For example, a future "provider staff member" is deliberately left out (multi-staff accounts are in the backlog).
2. **Emergency taps:** the main scenario reaches **5 taps** (4 when the customer has one vehicle), within your 6-tap target, provided the customer is already logged in.
3. **No-match handling in UC-10 (5a):** no request is created when nothing matches at the start. The customer gets alternatives straight away instead of waiting. Please confirm.

**Next document (M1 step 3):** activity diagrams for registration, discovery, provider verification, and the full emergency request flow with timeouts and fallback.
