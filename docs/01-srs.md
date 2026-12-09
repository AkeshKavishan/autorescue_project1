# AutoRescue — Software Requirements Specification (SRS)

| | |
|---|---|
| **Document** | `docs/01-srs.md` |
| **Version** | **1.0.5, approved** (Q1–Q8 2026-12-08; database, API, state-machine and UI decisions 2026-12-09) |
| **Date** | 2026-12-08 |
| **Based on** | `docs/00-project-plan.md` v0.3 (decisions D1–D9) |
| **Status** | Baseline for M1–M12. Changes are recorded in the change log below |

### Change log
| Version | Date | Change |
|---|---|---|
| 1.0.5 | 2026-12-09 | From UI decisions UI-4/5/7: FR-ADMIN-10 server-managed emergency and support contacts, FR-ASSIST-16 clarified, FR-USER-05 theme choice, NFR-REL-04 offline emergency numbers |
| 1.0.4 | 2026-12-09 | From state-machine decisions SM-1…SM-5: FR-ADMIN-08 suspension effects, FR-ADMIN-09 support interventions and audited corrections, FR-ASSIST-17 customer informed of reassignment or intervention, BR-15 suspension rules, BR-16 no backward steps, FR-PROV-05 clarified |
| 1.0.3 | 2026-12-09 | From API decisions API-6/API-7: FR-AUTH-12 security notification on password change or reset; FR-REV-05 reviews show the author's first name only |
| 1.0.2 | 2026-12-09 | From database decisions DB-A/E/G: FR-PROV-11 provider capacity, BR-14, BR-02 extended, Section 6.2 retention replaced by the detailed policy in `docs/03-database.md` §8 |
| 1.0.1 | 2026-12-08 | FR-ASSIST-11 clarified: no cancellation after the provider has arrived (matches the plan's state machine) |
| 1.0 | 2026-12-08 | Product-owner decisions Q1–Q8 applied: password reset in MVP-B; discovery without an account; providers editable while pending; provisional retention; 18+; phone numbers in results; Colombo launch; 6-tap target |
| 0.1 | 2026-12-08 | First draft |

> **How to read this document.** Every requirement has an ID (for example `FR-DISC-03`) so that later documents, code, tests and Git commits can refer to it. **Shall** means the requirement is mandatory. **Should** means it is recommended but may be cut if time runs short. The **Release** column says when it is built: **A** = MVP-A (discovery), **B** = MVP-B (assistance), **L** = later (backlog, not in the MVP).

---

## 1. Introduction

### 1.1 Purpose
This document defines **what** AutoRescue must do and **how well** it must do it, for the MVP. It is the reference for design (M1), implementation (M2–M10), testing (M11–M12) and the Google Play listing.

### 1.2 Product scope
AutoRescue is an Android mobile app with a backend service and a small admin website. It helps vehicle owners in Sri Lanka:
1. **find** verified garages and roadside assistance providers that can actually service their vehicle and problem, near their location (**MVP-A**), and
2. **request** emergency roadside assistance from those providers and follow the job until it is completed (**MVP-B**).

Providers use the same app to manage their business profile and respond to requests. Administrators verify providers and moderate the platform.

### 1.3 Definitions

| Term | Meaning |
|---|---|
| **Visitor** | Anyone using the app without logging in. A visitor can search for providers, view them and call them (Q2) |
| **Customer** | A registered, logged-in vehicle owner. Can do everything a visitor can, plus save vehicles and send assistance requests |
| **Provider** | A business or individual offering vehicle services: garage, mobile mechanic, towing, battery, tyre or other |
| **Admin** | An AutoRescue staff member using the admin website |
| **Vehicle category** | The body type: car, motorcycle, three-wheeler, van, lorry, bus |
| **Fuel type / powertrain** | Petrol, diesel, hybrid, plug-in hybrid, electric, LPG/CNG. "Electric vehicle" = any category + electric |
| **Service** | Something a provider offers, for example tyre repair or towing |
| **Problem type** | What the customer reports, for example "flat tyre". Each problem maps to one or more services |
| **Service radius** | How far from their registered location a provider is willing to work, in km |
| **Assistance request** | A customer's request for help with one vehicle and one problem at one location |
| **Attempt** | One offer of a request to one provider. A request can have several attempts, one at a time |
| **Attempt timeout** | Time a provider has to answer an offer. Default **2 minutes** |
| **Request expiry** | Total time a request may wait for acceptance. Default **15 minutes** |
| **Verified provider** | A provider whose verification an admin has approved |

### 1.4 References
- `docs/00-project-plan.md`: plan, architecture, decisions D1–D9
- Sri Lanka Personal Data Protection Act No. 9 of 2022 (to be reviewed before launch)
- Google Play Developer Program Policies, current at the time of publication (to be checked in M12)

---

## 2. Overall description

### 2.1 Product perspective
A new, standalone system with three parts:

| Part | Technology | Users |
|---|---|---|
| Mobile app | Flutter (Android first) | Customers, providers |
| Backend API + admin website | Java 21, Spring Boot, Thymeleaf | All, via the app or browser |
| Database | PostgreSQL 17 + PostGIS 3.5 | Backend only |

External services: Google Maps SDK (map display), Firebase Cloud Messaging (push notifications).

### 2.2 User classes

| Class | Description | Technical skill | Main needs |
|---|---|---|---|
| Visitor | Has the app but no account, or isn't logged in | Low | Find and call help immediately, no sign-up barrier |
| Customer (planning) | Looking for a garage for a known issue | Low–medium | Trustworthy list, filters, phone number |
| Customer (stranded) | Broken down, possibly stressed, at the roadside, weak signal | Low | Very few taps, big buttons, clear status, a phone number |
| Provider | Garage owner or mechanic, often busy with hands-on work | Low–medium | Simple on/off availability, loud notification for new offers, one-tap accept |
| Admin | AutoRescue staff (initially the developer) | High | Fast verification queue, account suspension |

### 2.3 Operating environment
- **Android 8.0 (API 26) or newer**, phones only for the MVP. The exact minimum is confirmed in M8 against current Flutter and Google Play requirements.
- Mobile data networks with weak or intermittent signal.
- Backend runs on a Linux server with Docker. The admin website is used in a current desktop browser.

### 2.4 Design and implementation constraints
- C-01: Technology stack per the plan (Flutter, Java 21, Spring Boot, Maven, PostgreSQL + PostGIS, FCM).
- C-02: Single developer: prefer simple, well-supported solutions over clever ones.
- C-03: No paid third-party APIs in the MVP beyond Google Maps SDK map display.
- C-04: No continuous **background** location access.
- C-05: All times stored in UTC. All user-visible text goes through localization from day one (English first).
- C-06: Country-neutral data model (country code on users and providers) for future expansion.

### 2.5 Assumptions and dependencies
- A-01: Providers have an Android smartphone with mobile data during working hours.
- A-02: The launch district is **Colombo** (Q7). Enough providers there are onboarded **before** public release (a business task, not a software one). Seed and test data use Colombo-area locations.
- A-03: Push notifications may arrive late or not at all. The app never depends on them alone.
- A-04: The customer's phone can provide a GPS location. If not, the customer can place a pin on the map manually.

---

## 3. Functional requirements

### 3.1 Accounts and authentication (AUTH)

| ID | Requirement | Release |
|---|---|---|
| FR-AUTH-01 | The system **shall** let a person register as **CUSTOMER** or **PROVIDER** with full name, email, mobile phone number and password. | A |
| FR-AUTH-02 | The system **shall** reject registration if the email is already used. Email comparison ignores letter case. | A |
| FR-AUTH-03 | Passwords **shall** be at least 8 characters, contain a letter and a digit, and must not equal the email. | A |
| FR-AUTH-04 | The system **shall** let a registered user log in with email and password, and keep them logged in using a refresh token, until logout, token expiry or account suspension. | A |
| FR-AUTH-05 | The system **shall** let a user log out, which invalidates the refresh token on the server. | A |
| FR-AUTH-06 | Each account **shall** have exactly one role: CUSTOMER, PROVIDER or ADMIN (D4). ADMIN accounts **shall not** be self-registered. | A |
| FR-AUTH-07 | A suspended or deleted account **shall not** be able to log in or use existing tokens. | A |
| FR-AUTH-08 | The system **shall** let a user reset a forgotten password through a single-use, time-limited link (valid 30 minutes) sent to their registered email. The response **shall** be identical whether or not the email exists, so accounts can't be discovered this way (Q1). | B |
| FR-AUTH-09 | Phone number verification by SMS OTP. | L |
| FR-AUTH-10 | Registration **shall** require the user to confirm they are **18 or older** and to accept the terms of use and privacy policy. The date and version of acceptance **shall** be stored. The age rule is subject to legal review before launch (Q5). | A |
| FR-AUTH-11 | Logging in **shall not** be required for discovery (Section 3.6). It **shall** be required for vehicles, assistance requests, reviews, notifications and all provider and admin functions (Q2). | A |
| FR-AUTH-12 | After a password **change** or **reset**, the system **shall** end every other session immediately (the device that made the change stays logged in) and **shall** send the user a security notification ("Your password was changed"): in-app/push, plus email once the email service is available. | A (notification: B) |

### 3.2 User profile (USER)

| ID | Requirement | Release |
|---|---|---|
| FR-USER-01 | A user **shall** be able to view and edit their name and phone number. | A |
| FR-USER-02 | A user **shall** be able to change their password by entering the current one. | A |
| FR-USER-03 | A user **shall** be able to delete their account **in the app**, and also through a **web page** reachable without the app (Google Play requirement). | B |
| FR-USER-04 | On account deletion, personal data **shall** be removed or anonymised. Records needed by other users (completed jobs, reviews) **shall** be kept without identifying the deleted person. | B |
| FR-USER-05 | A user **shall** be able to choose a **light or dark** theme (light by default), stored on the device. | A |

### 3.3 Vehicles (VEH)

| ID | Requirement | Release |
|---|---|---|
| FR-VEH-01 | A customer **shall** be able to add multiple vehicles. | A |
| FR-VEH-02 | Each vehicle **shall** have a category and a fuel type (required), a brand (required), a model (chosen from a list, **or** free text if not listed), and a manufacture year (required). Registration number, transmission, nickname and notes are optional. | A |
| FR-VEH-03 | A customer **shall** be able to edit and delete their own vehicles. A vehicle used in past requests is hidden (soft-deleted), not physically deleted. | A |
| FR-VEH-04 | A customer **shall not** be able to see or change another customer's vehicles. | A |
| FR-VEH-05 | The brand/model list **shall** be seeded with common vehicles in Sri Lanka and be extendable by admins without an app update. | A |

### 3.4 Catalogue data (CAT)

| ID | Requirement | Release |
|---|---|---|
| FR-CAT-01 | The system **shall** provide lists of vehicle categories, fuel types, services and problem types to the app. | A (problems: B) |
| FR-CAT-02 | New services, problem types, brands and models **shall** be addable as data, without changing code. | A |
| FR-CAT-03 | Each problem type **shall** map to one or more services (for example "flat tyre" → tyre repair, emergency roadside repair, towing). | B |
| FR-CAT-04 | Items **shall** be deactivated rather than deleted once in use. | A |

### 3.5 Provider management (PROV)

| ID | Requirement | Release |
|---|---|---|
| FR-PROV-01 | A PROVIDER account **shall** be able to create exactly one business profile: business name, provider type, description, business phone, address, city, district, **map location** and **service radius** (km). | A |
| FR-PROV-02 | A provider **shall** be able to choose the services they offer from the catalogue. | A |
| FR-PROV-03 | A provider **shall** be able to declare vehicle compatibility as category + fuel type pairs, where "all fuel types" is allowed (for example "vans, all fuel types" or "cars, electric only"). | A |
| FR-PROV-04 | A provider **shall** be able to set weekly operating hours per day, including closed days and 24-hour days. | A |
| FR-PROV-05 | A provider **shall** be able to switch **"accepting requests"** on and off at any time. Switching off stops **new** offers immediately; an offer already sent continues until it is answered or times out (SM-5). | A |
| FR-PROV-06 | A provider **shall** be able to upload verification documents (PDF, JPG or PNG, maximum 5 MB each). | A |
| FR-PROV-07 | A provider **shall** see their verification status: draft, pending review, approved, rejected (with reason) or suspended. | A |
| FR-PROV-08 | A provider **shall not** appear in any customer search until an admin has **approved** them. | A |
| FR-PROV-09 | Changing a provider's location, name or type after approval **should** send the profile back for review. | L |
| FR-PROV-10 | A provider **shall** be able to edit their profile, services, compatibility, hours and documents while verification is **pending**. The admin always reviews the latest version, and the profile stays hidden from discovery until approved (Q3, FR-PROV-08). | A |
| FR-PROV-11 | A provider **shall** set a **concurrent-job capacity**, the number of assistance jobs they can handle at once (default **1**, range 1–20), and may change it, but not below their current number of active jobs (DB-A). | B |

### 3.6 Garage discovery (DISC)

| ID | Requirement | Release |
|---|---|---|
| FR-DISC-01 | A **visitor or customer** **shall** be able to search for providers by choosing a vehicle category + fuel type and a service. A logged-in customer **shall** also be able to pick one of their saved vehicles instead (Q2). | A |
| FR-DISC-02 | The search **shall** use the device's current location, after asking for location permission **at that moment** (not at app start). If permission is denied or GPS fails, the customer **shall** be able to place a pin on the map. | A |
| FR-DISC-03 | Results **shall** include only providers that are **approved**, **not suspended**, **offer the service**, **support the vehicle** (category, and fuel type where declared), and are within **both** the customer's search radius **and** the provider's own service radius. | A |
| FR-DISC-04 | The default search radius **shall** be 15 km, adjustable up to 50 km. | A |
| FR-DISC-05 | Results **shall** be shown as a **list** and on a **map**, and be sortable by **Recommended** (ranking score, Section 4) or **Distance**. | A |
| FR-DISC-06 | Each result **shall** show name, provider type, straight-line distance (labelled approximate), rating summary, open/closed now, the **business phone number with a Call button** (Q6), and **why it matched** (for example "2.4 km · Tyre repair · Supports motorcycles"). | A |
| FR-DISC-07 | A customer **shall** be able to open a provider's details page: description, services, supported vehicles, weekly hours, rating and reviews, a **Call** button, and a **Directions** button that opens the phone's maps app. | A (reviews: B) |
| FR-DISC-08 | If nothing matches, the app **shall** say so clearly and offer to widen the radius or change the service. | A |
| FR-DISC-09 | The app **shall not** display or promise an arrival time (ETA). | A |
| FR-DISC-10 | Discovery (search, provider details, call, directions) **shall** work **without an account**. Trying to send an assistance request while not logged in **shall** lead to login or registration, then return the user to their request with the details already entered (Q2). | A (return-to-request: B) |

### 3.7 Emergency assistance (ASSIST)

See Section 4 (business rules) and `docs/04-request-state-machine.md` (M1 step 8) for the full lifecycle.

| ID | Requirement | Release |
|---|---|---|
| FR-ASSIST-01 | A customer **shall** be able to create an assistance request by selecting a vehicle, a problem type, an optional description (max 500 characters), confirming the location on a map with an optional location note, and choosing one provider from the matching list. | B |
| FR-ASSIST-02 | Before sending, the app **shall** tell the customer that if the chosen provider doesn't respond within the attempt timeout, the request is **automatically offered to the next best matching provider**. | B |
| FR-ASSIST-03 | The request **shall** be offered to **one provider at a time** (D1), never to several at once. | B |
| FR-ASSIST-04 | A provider with an open offer **shall** receive a push notification and see the offer in the app with a **countdown** of the remaining time. | B |
| FR-ASSIST-05 | Before accepting, a provider **shall** see the vehicle, problem, description, approximate distance and general area, but **not** the exact location or the customer's phone number. | B |
| FR-ASSIST-06 | A provider **shall** be able to accept or reject an offer (reject with an optional reason). | B |
| FR-ASSIST-07 | On rejection or timeout, the system **shall** automatically offer the request to the next eligible provider not already tried, re-checking availability at that moment. | B |
| FR-ASSIST-08 | After acceptance, both sides **shall** see each other's phone number, and the provider **shall** see the exact location with a Directions button. | B |
| FR-ASSIST-09 | The assigned provider **shall** be able to move the job through **On the way → Arrived → In progress → Completed**. For workshop jobs, **Accepted → In progress** directly is allowed. | B |
| FR-ASSIST-10 | The customer **shall** see the current status, the provider's name and phone, and a timeline of status changes. The status screen **shall** refresh on its own (polling) even if push notifications fail. | B |
| FR-ASSIST-11 | The customer **shall** be able to cancel while the request is pending, and after acceptance **with a reason**. The assigned provider **shall** be able to cancel after acceptance **with a reason**. After acceptance, cancellation is possible only **until the provider has arrived** (statuses `ACCEPTED` and `ON_THE_WAY`). After that, problems go to support. | B |
| FR-ASSIST-12 | A customer **shall not** have more than one active request at a time. | B |
| FR-ASSIST-13 | Sending the same request twice (double tap, retry on bad signal) **shall not** create two requests. | B |
| FR-ASSIST-14 | When a request ends as **REJECTED** or **EXPIRED**, the customer **shall** be shown alternatives: call a provider directly from the list, widen the radius, or try again. | B |
| FR-ASSIST-15 | A customer **shall** be able to see their past requests. A provider **shall** be able to see their past jobs. | B |
| FR-ASSIST-16 | The emergency flow **shall** show safety guidance: move to a safe place, use hazard lights, don't attempt repairs in traffic. For accidents with injuries, it shall point to emergency numbers **first**. The emergency numbers come from the server-managed list (FR-ADMIN-10), are verified against official Sri Lankan sources before launch, and stay available offline (NFR-REL-04). | B |
| FR-ASSIST-17 | When a job is reassigned or put under a support intervention, the customer (and the provider, where relevant) **shall** be notified immediately, and the app **shall** show the replacement request or "Support is handling this job" with the support contact. | B |

### 3.8 Notifications (NOTIF)

| ID | Requirement | Release |
|---|---|---|
| FR-NOTIF-01 | The system **shall** send push notifications for: new offer (provider), offer withdrawn (provider), request accepted, each status change, auto-fallback to another provider, request rejected/expired/cancelled (customer), and provider verification decision. | B |
| FR-NOTIF-02 | Every notification **shall** also be stored and listed in an in-app notifications screen, with read/unread state. | B |
| FR-NOTIF-03 | A device **shall** register its push token after login and remove it on logout. | B |

### 3.9 Reviews (REV)

| ID | Requirement | Release |
|---|---|---|
| FR-REV-01 | A customer **shall** be able to rate a **completed** request once: 1–5 stars plus an optional comment (max 1,000 characters). | B |
| FR-REV-02 | A provider's average rating and review count **shall** be updated after each review and shown in search and on the provider's page. | B |
| FR-REV-03 | Admins **shall** be able to hide inappropriate reviews. Hidden reviews don't count towards the average. | B |
| FR-REV-04 | Users reporting reviews. | L |
| FR-REV-05 | Public reviews **shall** show only the author's **first name** (or nothing if the account was deleted), never their full name, email, phone number or account id. | B |

### 3.10 Administration (ADMIN), on the web

| ID | Requirement | Release |
|---|---|---|
| FR-ADMIN-01 | An admin **shall** log in to the admin website with email and password. Only ADMIN accounts are allowed. | A |
| FR-ADMIN-02 | An admin **shall** see a queue of providers pending verification, view their profile and documents, and **approve** or **reject** (reason required). | A |
| FR-ADMIN-03 | An admin **shall** be able to search users and providers, and **suspend** or **reactivate** them (reason required). | A |
| FR-ADMIN-04 | An admin **shall** be able to view assistance requests with their full status and attempt history. | B |
| FR-ADMIN-05 | An admin **shall** be able to manage catalogue data: services, problem types, brands and models. | A |
| FR-ADMIN-06 | Every admin action that changes data **shall** be recorded in an audit log (who, what, when, why). | A |
| FR-ADMIN-07 | An admin **should** see basic statistics: counts of users, providers by status, and requests by status. | B |
| FR-ADMIN-08 | Suspending an account **shall** take effect atomically. **Customer:** an unaccepted request is cancelled (`CANCELLED_BY_ADMIN`). **Provider:** no new offers or acceptances; open offers are withdrawn and move to the next eligible provider; an `ACCEPTED` job (provider not yet on the way) is moved to a replacement request (`REASSIGNED_BY_ADMIN`) and the customer notified immediately. Jobs already `ON_THE_WAY`, `ARRIVED` or `IN_PROGRESS` are **never silently cancelled**: a support intervention opens and the customer is notified. Every affected request is audited (BR-15). | B |
| FR-ADMIN-09 | An admin **shall** see a queue of open support interventions and resolve each one by reassigning, closing as completed, cancelling, or **correcting a status** (including a backward correction). A reason is required, and an audit entry and history row are written (SM-3). | B |
| FR-ADMIN-10 | Authorised admins **shall** manage, per country, the **emergency numbers** (service name, number, description, source, last-verified date) and the **AutoRescue support contacts** (phone, WhatsApp, email). Every change is audited. A country with emergency numbers can never be left with none, and invalid numbers are refused. No support number is shown until the owner provides one. | A |

---

## 4. Business rules

| ID | Rule |
|---|---|
| BR-01 | **Ranking** (Recommended sort): `score = 0.55·distanceScore + 0.30·ratingScore + 0.15·reliabilityScore`. Distance score = 1 − distance/radius. Rating uses a Bayesian average, so a few reviews don't dominate. Reliability = accepted ÷ (accepted + rejected + timed-out **attempts**), neutral 0.5 until 5 attempts. |
| BR-02 | For **emergency** matching, a provider must also be **accepting requests**, **below their job capacity** (BR-14) and **open now** (or open 24 hours), in the provider's time zone. Discovery shows closed providers too, marked "Closed now". |
| BR-03 | **Attempt timeout** default 2 minutes; **request expiry** default 15 minutes; **max attempts** default 5. All three are configurable without code changes. An attempt never outlives its request. |
| BR-04 | A request becomes **EXPIRED** when the request expiry passes without acceptance. |
| BR-05 | A request becomes **REJECTED** when, before expiry, no eligible provider is left to offer, or the maximum number of attempts is reached. |
| BR-06 | A single provider's rejection or timeout ends only that **attempt** (status REJECTED or TIMED_OUT), never the request. |
| BR-07 | The same provider is never offered the same request twice. At most one offer is open per request at any time. |
| BR-08 | An acceptance arriving after the offer timed out or was withdrawn is refused, and the provider is told the offer is no longer available. |
| BR-09 | A customer may have at most one request in PENDING, ACCEPTED, ON_THE_WAY, ARRIVED or IN_PROGRESS. |
| BR-10 | Exact customer location and phone numbers are revealed to a provider only after that provider accepts. |
| BR-11 | Only the customer of a **COMPLETED** request may review it, once. |
| BR-12 | Every request status change is recorded with time, actor (customer, provider or system) and reason. Every attempt is recorded with offer time, response time and outcome. |
| BR-13 | Providers appear in discovery only while **APPROVED**. Suspension hides them immediately, and any open offer to them is withdrawn. |
| BR-14 | A provider's accepted, unfinished jobs (`ACCEPTED`, `ON_THE_WAY`, `ARRIVED`, `IN_PROGRESS`) **never exceed** their capacity, even when acceptances happen at the same moment. An acceptance that would exceed it is refused with `PROVIDER_AT_CAPACITY`, the offer is withdrawn, and the request moves to the next provider immediately. |
| BR-15 | Suspension rules (FR-ADMIN-08) are applied in **one transaction**. A suspended provider can **never** be assigned a job, even if a suspension and an acceptance happen at the same moment (database-enforced). |
| BR-16 | Request statuses **never move backwards** through customer or provider actions. Only the provider marks a job `COMPLETED` (customer confirmation is a future enhancement). Mistakes are corrected only by an admin through the audited support process (FR-ADMIN-09). |

---

## 5. Non-functional requirements

| ID | Category | Requirement | How it is checked |
|---|---|---|---|
| NFR-PERF-01 | Performance | 95% of API calls respond within **2 seconds**, excluding external services, with 1,000 providers in the database. | Load test in M11 |
| NFR-PERF-02 | Performance | The nearby-provider search uses a spatial (GiST) index. | `EXPLAIN` in M6 |
| NFR-PERF-03 | Performance | An attempt timeout is acted on within **15 seconds** of its deadline. | Scheduler test in M9 |
| NFR-REL-01 | Reliability | Target **99.5%** monthly availability after launch (a target to measure, not a guarantee). | Uptime monitor from M11 |
| NFR-REL-02 | Reliability | Automated daily database backups, with a restore tested at least once before launch. | M11 checklist |
| NFR-REL-03 | Reliability | The app handles no network or slow network with clear messages and retry, never a crash or a frozen screen. | Manual tests in M8–M10 |
| NFR-REL-04 | Reliability | Emergency numbers **shall** be available with no connection: the app ships with a bundled list and caches the latest list from the server. | Offline test in M8 and M12 |
| NFR-SEC-01 | Security | HTTPS only in production. | M11 |
| NFR-SEC-02 | Security | Passwords hashed with BCrypt or Argon2. Never logged or returned by the API. | Code review, tests |
| NFR-SEC-03 | Security | Access tokens valid about 15 minutes. Refresh tokens rotate on every use and are stored only hashed. | Tests in M3 |
| NFR-SEC-04 | Security | Role- and ownership-based access on every endpoint. A user can never read or change another user's data. | Security tests in M3–M10 |
| NFR-SEC-05 | Security | Rate limits on login, registration, password reset, request creation, and **public (not logged-in) search**, per device/IP. | Tests in M3, M6, M9 |
| NFR-SEC-06 | Security | All input validated on the server. Database access only through parameterised queries (JPA). | Code review |
| NFR-SEC-07 | Security | Verification documents stored privately and downloadable only by admins. | Tests in M5, M7 |
| NFR-SEC-08 | Security | No secrets in source code or Git. | `.gitignore`, review before each commit |
| NFR-PRIV-01 | Privacy | Location is requested only when needed, foreground only. | Android manifest review |
| NFR-PRIV-02 | Privacy | Logs never contain passwords, tokens, exact coordinates or document contents. | Log review |
| NFR-PRIV-03 | Privacy | Precise request locations are kept for a limited period (Section 6.2, provisional) and then reduced or removed. | Scheduled job in M11 |
| NFR-USE-01 | Usability | The emergency flow takes **no more than 6 taps** from the home screen to sending a request, for a **logged-in** customer with one saved vehicle and working GPS (Q8). | Usability test in M12 |
| NFR-USE-02 | Usability | Touch targets at least 48 × 48 dp. Text readable at the system's large font setting. | M8 review |
| NFR-ACC-01 | Accessibility | Screen-reader labels on all buttons and icons. Information is never conveyed by colour alone. | M8 review |
| NFR-MAINT-01 | Maintainability | Backend organised by feature modules (plan, Section 5). Business logic covered by unit and integration tests (Testcontainers + PostGIS). | CI from M2 |
| NFR-MAINT-02 | Maintainability | Every database change is a versioned Flyway migration. | M2 onwards |
| NFR-PORT-01 | Localisation | All app text comes from localisation files. Sinhala and Tamil can be added without code changes. | M8 review |
| NFR-COMP-01 | Compatibility | Works on Android phones from the minimum version in Section 2.3 with screen widths of 360 dp and above. | Emulator + real-device tests |

---

## 6. Data requirements

### 6.1 Main data entities
Users, refresh tokens, device tokens, vehicles, vehicle categories, fuel types, brands, models, providers, provider services, provider vehicle compatibility, provider operating hours, provider verification documents, services, problem types, assistance requests, assistance request attempts, request status history, reviews, notifications, and admin audit log. The full design is in `docs/03-database.md` (M1 step 6), based on Section 6 of the plan.

### 6.2 Data retention (provisional, Q4)

The detailed, approved policy is in **`docs/03-database.md` §8** (data classification, retention per table, and exactly what account deletion erases or anonymises). In summary:

| Data | Kept for | Then |
|---|---|---|
| Account data | While the account exists | Anonymised or erased on deletion |
| Exact request location and free text | 90 days after the request closes | Location rounded to about 1 km, text erased |
| Anonymous request records, offers and status history | 3 years after closing | Deleted |
| Reviews | 3 years after posting | Deleted (comment erased earlier if the author deletes their account) |
| Verification documents | While the provider is active, + 1 year after rejection or closure | Deleted (files too) |
| Notifications | 90 days | Deleted |
| Admin audit log | 3 years | Deleted |
| Application logs / backups | 30 days | Deleted / overwritten |

All periods must be confirmed against Sri Lanka's Personal Data Protection Act before launch (M11).

---

## 7. External interface requirements

| Interface | Requirement |
|---|---|
| Mobile ↔ backend | REST/JSON over HTTPS under `/api/v1`, JWT bearer tokens, RFC 9457 error format (plan, Section 6A) |
| Admin website | Server-rendered pages under `/admin`, session login with CSRF protection |
| Google Maps | Maps SDK for Android for map display only. "Directions" opens the phone's maps app. No paid Places/Directions API calls in the MVP |
| Firebase Cloud Messaging | Push notifications to Android devices |
| Phone dialler | "Call" buttons open the phone dialler with the number filled in |
| Email service | A transactional email service sends password-reset emails (FR-AUTH-08). The provider is chosen in M10, preferring a free tier; credentials only in environment variables |

---

## 8. Out of scope for the MVP
Payments and price estimates · live provider tracking · broadcasting requests to several providers · AI problem classification · polygon service areas · complaints workflow (a support email is used instead) · review reporting by users · multi-staff provider accounts · several roles per account · Sinhala/Tamil translations (prepared for, not done) · iOS release · React admin · analytics dashboards · SMS OTP. Full list in `BACKLOG.md`.

---

## 9. Product-owner decisions (resolved 2026-12-08)

| # | Question | Decision | Applied in |
|---|---|---|---|
| Q1 | Password reset by email in the MVP? | **Yes, MVP-B** | FR-AUTH-08, Section 7 |
| Q2 | Discovery without an account? | **Yes** for search, details and calling; **login required** to send an assistance request | FR-AUTH-11, FR-DISC-01, FR-DISC-10, NFR-SEC-05 |
| Q3 | Edit profile while verification is pending? | **Yes**, but **not publicly visible until approved** | FR-PROV-10, FR-PROV-08 |
| Q4 | Data retention periods? | **Accepted provisionally**, to be reviewed against Sri Lanka's PDPA before launch | Section 6.2, NFR-PRIV-03 |
| Q5 | Minimum user age? | **18+**, subject to legal review | FR-AUTH-10 |
| Q6 | Phone numbers in search results? | **Yes** | FR-DISC-06 |
| Q7 | Launch district? | **Colombo** | A-02 |
| Q8 | Six-tap emergency target? | **Yes** | NFR-USE-01 |

**Pre-launch legal review items (M11):** retention periods (Q4), minimum age (Q5), privacy policy and terms of use, and consent wording.

---

## 10. Traceability: requirements to milestones

| Area | Requirements | Built in |
|---|---|---|
| AUTH, USER (except deletion and password reset) | FR-AUTH-01…07, 10…11, FR-USER-01…02 | M3 |
| Catalogue, vehicles | FR-CAT-*, FR-VEH-* | M4 |
| Providers | FR-PROV-* | M5 |
| Discovery API | FR-DISC-*, BR-01…02 | M6 |
| Admin web | FR-ADMIN-01…03, 05…06 | M7 |
| Mobile app, MVP-A | Screens for all "A" requirements | M8 |
| Assistance | FR-ASSIST-*, BR-03…13 | M9 |
| Notifications, reviews, password reset | FR-NOTIF-*, FR-REV-*, FR-AUTH-08 | M10 |
| Account deletion, privacy, security hardening | FR-USER-03…04, NFR-SEC-*, NFR-PRIV-* | M11 |
| Usability and release checks | NFR-USE-*, NFR-COMP-* | M12 |
