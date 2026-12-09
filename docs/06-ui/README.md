# AutoRescue — Screens, Navigation and Visual Design (M1 step 9)

| | |
|---|---|
| **Document** | `docs/06-ui/README.md` |
| **Version** | 1.0.1, **approved at M1 sign-off** 2026-12-09 (UI-1…UI-7; R-2 and R-3 subject to a final visual and branding review in M8) |
| **Date** | 2026-12-09 |
| **Consistent with** | SRS v1.0.5 · use cases v1.0 · activity diagrams v1.0 · state machines v1.0 · API v1.2 · architecture v1.4 · database v1.2 |
| **Design files** | Design system, logo, mockups and the emergency-journey test: §9–§11. Copies of every file are in this folder |

> **What this document decides.** *Which* screens exist, *how* users move between them, *what each screen must show and do*, and (since v1.0) *how it looks*: the approved visual direction, the design system and the clickable mockups. Each screen lists the API calls it uses and the requirements it serves, so nothing is designed that wasn't required, and nothing required is forgotten.

| Version | Date | Change |
|---|---|---|
| 0.1 | 2026-12-09 | Screens, navigation, states, decisions UI-1…UI-7 proposed |
| 1.0 | 2026-12-09 | UI-1…UI-7 approved and applied: design system, logo, 18 mockups (+ dark/offline boards), A12 contacts page, S22 theme choice, support placeholders, emergency-journey test |
| 1.0.1 | 2026-12-09 | M1 sign-off consistency check: S17 "Message" button and S06 "Share" removed (not in the SRS); P08 now starts at ACCEPTED with "I'm on my way" (matches R8 in the state machine); logo set completed for small sizes and dark backgrounds (§11) |

---

## 1. Design principles for this app

| # | Principle | Why (source) |
|---|---|---|
| P1 | **The stranded user comes first:** two big buttons on Home, "Emergency assistance" and "Find a garage" | User class "Customer (stranded)", SRS 2.2 |
| P2 | **Six taps or fewer** from Home to a sent request (logged in, one vehicle, GPS working) | NFR-USE-01 |
| P3 | **A phone number is always one tap away**, because calling is the most reliable channel in Sri Lanka | Plan §3, FR-DISC-06 |
| P4 | **Honest information:** distances say "approx.", no arrival times, a visible countdown for offers | FR-DISC-09, FR-ASSIST-04 |
| P5 | **Works on weak signal:** every screen has loading, offline and retry states, and nothing typed is lost | NFR-REL-03 |
| P6 | **Readable in sunlight and under stress:** high contrast, large text, 48 dp touch targets, no meaning by colour alone | NFR-USE-02, NFR-ACC-01 |
| P7 | **Safety before repairs:** accident guidance and emergency numbers sit above everything else in the emergency flow | FR-ASSIST-16 |
| P8 | **Ready for Sinhala and Tamil:** no text baked into images, and layouts allow ~30% longer words | NFR-PORT-01 |

---

## 2. Navigation

### 2.1 Customer / visitor app

```mermaid
flowchart TB
  SPL[S01 Splash] --> ONB{First launch?}
  ONB -- yes --> S02[S02 Onboarding<br/>1–3 cards]
  ONB -- no --> HOME
  S02 --> HOME[S03 Home<br/>Emergency · Find a garage]
  HOME --> S04[S04 Find a garage<br/>vehicle + service]
  S04 --> S05[S05 Results<br/>list ↔ map]
  S05 --> S06[S06 Provider details<br/>Call · Directions · Reviews]
  HOME --> EMG[S12 Emergency start]
  EMG -- not logged in --> S07[S07 Log in / S08 Register]
  S07 --> EMG
  EMG --> S13[S13 Vehicle + problem] --> S14[S14 Confirm location] --> S15[S15 Choose provider] --> S16[S16 Confirm & send]
  S16 --> S17[S17 Request status<br/>countdown · provider · timeline]
  S17 -- REJECTED / EXPIRED --> S18[S18 Alternatives]
  S17 -- COMPLETED --> S19[S19 Review]
  subgraph TABS["Bottom tabs (logged-in customer)"]
    T1[Home] --- T2[Requests S20] --- T3[Vehicles S10] --- T4[Alerts S21] --- T5[Profile S22]
  end
```

A **visitor** (not logged in) sees Home with only two tabs, **Home** and **Sign in**. Discovery (S04–S06) works fully without an account (SRS Q2).

### 2.2 Provider app (same app, provider role)

```mermaid
flowchart TB
  REG[S08 Register as provider] --> P01[P01 Business details<br/>+ map pin + radius]
  P01 --> P02[P02 Services & vehicles] --> P03[P03 Opening hours] --> P04[P04 Documents & submit]
  P04 --> P05[P05 Verification status]
  P05 -- APPROVED --> P06[P06 Dashboard<br/>availability · capacity · open offer]
  P06 --> P07[P07 Offer<br/>countdown · Accept / Reject]
  P07 -- accepted --> P08[P08 Active job<br/>exact location · call · status buttons]
  subgraph TABS["Bottom tabs (provider)"]
    U1[Dashboard] --- U2[Jobs P09] --- U3[Business P10] --- U4[Alerts S21] --- U5[Profile S22]
  end
```

A new offer opens P07 straight from the push notification, with a **loud, distinct alert sound** (plan risk 3.1-2).

---

## 3. Screen inventory

**Release:** A = MVP-A (discovery), B = MVP-B (assistance). **Mockup:** ★ = full clickable mockup (§10), ○ = built in M8 from the design system and this table.

### 3.1 Shared, visitor and customer

| ID | Screen | Must show / do | API | Requirements | Rel. | Mockup |
|---|---|---|---|---|---|---|
| S01 | Splash | Logo while restoring the session | `/auth/refresh` | FR-AUTH-04 | A | ○ |
| S02 | Onboarding | 1–3 short cards: what the app does, location use explained, choose "I need help" or "I'm a provider" | — | NFR-PRIV-01 | A | ○ |
| S03 | **Home** | Two large buttons; active-request banner (if any); recent providers; visitor sign-in hint | `/assistance-requests/my` | P1, FR-AUTH-11 | A | ★ |
| S04 | Find a garage | Saved vehicle **or** category + fuel; service; Search | catalogue endpoints | FR-DISC-01, 02 | A | ★ |
| S05 | **Results** | List ↔ map toggle; sort; radius; each row: name, type, "3.7 km approx.", rating, open now, **Call**, why matched; empty state with "Widen radius" | `/providers/nearby` | FR-DISC-03…09 | A | ★ |
| S06 | **Provider details** | Description, services, vehicles, hours, reviews (first names only), **Call**, **Directions**, "Request help" | `/providers/{id}`, `/reviews` | FR-DISC-07, FR-REV-05 | A | ★ |
| S07 | Log in | Email, password, Forgot password; errors per API codes | `/auth/login` | FR-AUTH-04 | A | ○ |
| S08 | Register | Role, name, email, phone, password, **18+ checkbox**, terms link | `/auth/register` | FR-AUTH-01…03, 10 | A | ○ |
| S09 | Forgot / reset password | Email form; "check your email"; new-password form | password-reset endpoints | FR-AUTH-08 | B | ○ |
| S10 | My vehicles | List, add, edit, delete | `/vehicles` | FR-VEH-01…04 | A | ○ |
| S11 | Add / edit vehicle | Category, fuel, brand → model or "Other", year, optional details | `/vehicles`, catalogue | FR-VEH-02 | A | ○ |
| S12 | **Emergency start: safety** | "Are you safe?" guidance; **accident with injuries: call 119 / 1990 first** (big buttons) | — | FR-ASSIST-16 | B | ★ |
| S13 | **Vehicle + problem** | One-vehicle auto-select; problem grid with icons; optional description | `/problem-types` | FR-ASSIST-01 | B | ★ |
| S14 | **Confirm location** | Map with draggable pin; accuracy hint; location note | — | FR-DISC-02 | B | ★ |
| S15 | **Choose provider** | Ranked list (emergency mode), capacity-aware; Call buttons | `/providers/nearby?emergency=true` | FR-ASSIST-01, BR-02 | B | ★ |
| S16 | **Confirm & send** | Summary; fallback notice "If they don't respond in 2 min we'll contact the next best match"; **Send** | `POST /assistance-requests` | FR-ASSIST-02, 13 | B | ★ |
| S17 | **Request status** | `PENDING`: countdown, "Contacting provider 2 of up to 5". `ACCEPTED`+: provider name, **Call**, status steps, timeline; Cancel (only when allowed); **support banner** if an intervention is open; auto-opens a **replacement** request; polls every ~10 s | `GET /assistance-requests/{id}`, `/timeline`, `/cancel` | FR-ASSIST-08…11, 17 | B | ★ |
| S18 | Request closed: alternatives | REJECTED / EXPIRED explained; Call a provider, Widen radius, Try again, emergency numbers | `/providers/nearby` | FR-ASSIST-14 | B | ★ |
| S19 | Review | 1–5 stars, optional comment | `POST /reviews` | FR-REV-01 | B | ○ |
| S20 | Request history | List with status chips; open → S17 (read-only) | `/assistance-requests/my` | FR-ASSIST-15 | B | ○ |
| S21 | Alerts (notifications) | List, unread state, tap → deep link | `/notifications` | FR-NOTIF-02 | B | ○ |
| S22 | Profile & settings | Edit profile, change password, language, **Appearance: Light (default) / Dark / System** (FR-USER-05), support contact (hidden until real numbers exist, UI-5), privacy policy, log out, **Delete account** | `/users/me`, `/users/me/password` | FR-USER-01…03 | A (delete: B) | ○ |

### 3.2 Provider

| ID | Screen | Must show / do | API | Requirements | Rel. | Mockup |
|---|---|---|---|---|---|---|
| P01 | Business details | Name, type, phone, address, **map pin**, **service radius slider** (shows the circle on the map), roadside yes/no | `POST/PUT /providers…` | FR-PROV-01 | A | ★ |
| P02 | Services & vehicles | Service checklist; category × fuel grid with "all fuel types" | `PUT …/services`, `…/vehicle-compatibility` | FR-PROV-02, 03 | A | ○ |
| P03 | Opening hours | 7 days: closed / hours / 24 h; overnight hint | `PUT …/operating-hours` | FR-PROV-04, DB-B | A | ○ |
| P04 | Documents & submit | Upload (PDF/JPG/PNG, 5 MB); checklist of missing items from `PROFILE_INCOMPLETE`; **Submit for review** | `…/documents`, `…/submit` | FR-PROV-06, API-2 | A | ○ |
| P05 | Verification status | Pending / approved / rejected (reason, Fix and resubmit) / suspended | `GET /providers/me` | FR-PROV-07 | A | ○ |
| P06 | **Dashboard** | **Accepting requests** switch; capacity "1 of 2 jobs"; open-offer card with countdown; active jobs | `/providers/me`, `/offers`, `/jobs`, `PATCH …/availability` | FR-PROV-05, 11 | A/B | ★ |
| P07 | **Offer** | Vehicle, problem, description, **distance + area only**, big countdown; **Accept** / **Reject** (optional reason); "no longer available" and "at capacity" states | `/accept`, `/reject` | FR-ASSIST-04…06, BR-10 | B | ★ |
| P08 | **Active job** | Exact location map, **Directions**, customer name + **Call**, next-step button (On the way → Arrived → In progress → Completed), Cancel (reason, only before arrival), support banner | `PATCH …/status`, `/cancel` | FR-ASSIST-08, 09, 11 | B | ★ |
| P09 | Job history | Completed and cancelled jobs | `/providers/me/jobs` | FR-ASSIST-15 | B | ○ |
| P10 | Business profile | Edit details, services, hours, capacity; rating summary | `/providers/me` | FR-PROV-10, 11 | A | ○ |

### 3.3 Admin website (server-rendered, desktop browser)

| ID | Page | Purpose | Requirements | Rel. | Mockup |
|---|---|---|---|---|---|
| A01 | Admin login | Email and password, lockout message | FR-ADMIN-01, arch §5.9 | A | ○ |
| A02 | Dashboard | Counts, open interventions, reconciliation status | FR-ADMIN-07 | B | ○ |
| A03 | Verification queue | Pending providers, oldest first | FR-ADMIN-02 | A | ○ |
| A04 | Provider review | Profile, map, documents viewer, Approve / Reject (reason) | FR-ADMIN-02 | A | ★ |
| A05 | Users and providers | Search, view, **Suspend** (reason, preview of affected requests) / Reactivate | FR-ADMIN-03, 08 | A | ○ |
| A06 | **Needs support** | Open interventions queue | FR-ADMIN-09 | B | ★ |
| A07 | Resolve intervention | Reassign / Close as completed / Cancel / Correct status, with a reason | FR-ADMIN-09 | B | ○ |
| A08 | Requests monitor | Filter by status; request timeline with all attempts | FR-ADMIN-04 | B | ○ |
| A09 | Reviews | Hide or unhide with a reason | FR-REV-03 | B | ○ |
| A10 | Catalogue | Services, problems, brands, models | FR-ADMIN-05 | A | ○ |
| A11 | Audit log | Search admin actions | FR-ADMIN-06 | A | ○ |
| A12 | **Emergency & support contacts** | Per country: emergency numbers (name, number, description, source, last verified, active) and support phone/WhatsApp/email; validation; can't empty the list; audited | FR-ADMIN-10, UI-5, UI-7 | A | ★ |

**Totals:** 22 customer/shared screens, 10 provider screens, 12 admin pages. **18 full mockups (★)** cover every high-risk or stressful moment; the rest get simple layout references.

---

## 4. The emergency flow: tap count (NFR-USE-01)

| Tap | Screen | Action |
|---|---|---|
| 1 | S03 Home | "Emergency assistance" |
| 2 | S12 Safety | "I'm safe, continue" |
| — | S13 | Vehicle pre-selected (one vehicle) |
| 3 | S13 | Problem, e.g. "Flat tyre" |
| 4 | S14 | "Confirm location" |
| 5 | S15 | Choose a provider |
| 6 | S16 | "Send request" |

**6 taps, which meets the target exactly.** See UI-3 in §8 for a way to reach 5.

---

## 5. Every screen's states

Each ★ mockup will show these states, and each ○ screen will be built with them:

| State | Example |
|---|---|
| Loading | Skeleton rows, never a blank screen |
| Empty | "No providers found within 15 km" + Widen radius |
| Offline / error | "No connection", Retry, inputs kept |
| Refused (API code) | Messages from the API guide's error table, e.g. `OFFER_NO_LONGER_AVAILABLE` → "This request is no longer available" |
| Success | Confirmation, then the next step |
| Support intervention | Banner "Support is handling this job" + contact (S17, P08) |

---

## 6. Emergency numbers (server-managed, UI-7 approved; **verify before launch**)

| Service | Number | Source |
|---|---|---|
| Police emergency | **119** | Sri Lanka Police; telecom numbering list |
| Ambulance (Suwa Seriya, free) | **1990** | Ministry of Health service, telecom numbering list |
| Fire and rescue | **110** | Sri Lanka Police public notice, December 2025 |

Sources disagree in places (some list 110 as ambulance and fire, others older numbers). **Approved (UI-7):** the numbers are configuration, not code: table `emergency_contacts` (database v1.2), public `GET /api/v1/emergency-contacts?country=LK` with ETag (API v1.2), edited only by admins in A12 and audited. The list can never be empty and invalid numbers are refused. The app ships a bundled list and caches the latest one, so the numbers work with no internet (NFR-REL-04). Ready for more countries. Until a number is checked against official Sri Lankan sources (Police, Ministry of Health, Fire Service) its "last verified" date stays empty and A12 shows "Not yet verified for launch". **Final check: M12.**

---

## 7. Accessibility and language checklist (applies to all screens)

- Contrast ≥ 4.5:1 for text (WCAG AA); status chips use text **and** icon, never colour alone.
- Touch targets ≥ 48 × 48 dp; primary buttons full-width at the bottom (thumb reach).
- Screen-reader labels on every icon button; the countdown is announced every 30 s.
- System font scaling up to 200% without cut-off text.
- All text from localisation files (English at launch; Sinhala and Tamil ready).

---

## 8. Decisions UI-1…UI-7 (approved 2026-12-09)

The proposals as written for review, kept for the record. **What was approved** is in the table right after them.

| # | Question | Options | My recommendation |
|---|---|---|---|
| **UI-1** | **Visual direction and colours** | (a) **Trust & calm:** deep blue + safety orange accents · (b) **Roadside bold:** high-visibility orange/amber + charcoal · (c) your own brand colours or logo, if you have them | **(a)**: calm for stressed users. The orange highlights only emergencies and calls to action |
| **UI-2** | **Format of the screen designs** | (a) **Design canvas:** visual, clickable mockups you can view and comment on + a **Design System** page with colours, fonts and components that M8 code follows · (b) simple wireframe images in `docs/06-ui/` only | **(a)**, with exports saved into `docs/06-ui/` so the repository keeps a copy |
| **UI-3** | **Merge the safety screen into the problem screen?** Safety guidance as a prominent banner at the top of S13, with the 119/1990 buttons, saves one tap (**6 → 5**) | Merge / keep separate | **Keep separate** for the MVP. A full screen makes people actually read safety advice, and 6 taps meets the target |
| **UI-4** | **Light and dark themes** | Light only / both | **Both**: dark mode helps at night at the roadside. The design system covers both from the start |
| **UI-5** | **Support contact** shown on interventions and in Profile | Phone / WhatsApp / email (one or more) | Phone + WhatsApp (common in Sri Lanka). **You provide the actual number** before launch |
| **UI-6** | **App name and logo** | Keep "AutoRescue" and design a simple logo / you provide one | Keep the name; a simple original logo in part 2. Check name availability on Google Play and for trademarks in M12 |
| **UI-7** | **Where the emergency numbers live** (§6) | (a) A tiny `emergency_contacts` table (country, service, number, order) + public endpoint `GET /emergency-contacts?country=LK`, editable by admins · (b) bundled in the app (needs an app update to change) | **(a)**: one small table and one public endpoint; the app caches the last list for offline use. If approved: database v1.2, API v1.2, SRS FR-ASSIST-16 clarified |

### 8.1 What was approved and how it was applied

| # | Approved | Applied in |
|---|---|---|
| UI-1 | Deep blue primary + safety-orange highlights; clean, modern, uncluttered, accessible | Design system colours; orange only for emergency actions |
| UI-2 | Clickable mockups + complete design-system document; all design files saved in `docs/06-ui/` | §9, §10; folders `design-system/`, `mockups/` |
| UI-3 | Safety screen kept separate (6 taps); short instructions, clear Continue, emergency contacts easy to reach | S12: 4 short steps, "I'm safe, continue", numbers on the same screen; emergency icon in every flow top bar |
| UI-4 | Light (default) and dark, user choice, contrast verified, extra care for emergency buttons and warnings in dark | Token pairs checked WCAG AA in both themes; dark orange uses dark text; S22 Appearance setting |
| UI-5 | Phone + WhatsApp support, configurable, **no invented numbers** | `support_contacts` (empty until you provide them); A12 empty state; app hides support details while empty; mockups show "[added before launch]" |
| UI-6 | Keep "AutoRescue"; simple professional logo for icon, splash, login, website/admin, promo | §11 logo set |
| UI-7 | Server-managed emergency numbers; admin-only, audited, public API, offline cache, never empty/invalid, verify before launch, multi-country | Database v1.2, API v1.2, SRS v1.0.5 (FR-ADMIN-10, NFR-REL-04), architecture v1.4, A12 |

---

## 9. Design system

**Live:** "AutoRescue Design System" artifact (https://claude.ai/artifact/4J7cLVPVsbnrMVAS6a1frE). **Copy:** `docs/06-ui/design-system/`.

| File | What |
|---|---|
| `README.md` | Brand book: principles, colour (light/dark with contrast ratios), typography, spacing and responsive rules, components, icons and illustrations, logo rules, voice, emergency/support content, accessibility |
| `tokens.json` | All tokens: 23 colours × 2 themes, 9 text styles (Noto Sans + Sinhala + Tamil), spacing, radius, shadow, sizes. M8 turns this into the Flutter `ThemeData` (light + dark) |
| `components/<Name>/README.md`, `preview.html` | Button, EmergencyButton, ProviderCard, TextField, StatusChip, Banner, Countdown, BottomNav |
| `components/bundle.css` | The component styles (token-based) used by the previews and, later, the admin website |
| `assets/` | Logos and illustrations (SVG) |

## 10. Mockups

**Live and clickable:** "AutoRescue App Mockups (M1)" (https://claude.ai/artifact/2g62vWvxsqDA2Zd3KQw76A). Start on the **Overview** page; press **Play** to click through. Each phone screen has **Tweaks**: Theme (light/dark) and, where useful, State / Connection / GPS. **Copy:** `docs/06-ui/mockups/` (`*.dc.html` sources + `canvas.json`; export PNG/PDF from the canvas with the Export button on each artboard).

| Page | Screens |
|---|---|
| Customer: discovery | S03, S04, S05 (list/map/loading/empty), S06 |
| Customer: emergency flow | S12 (online/offline/first run), S13, S14 (accurate/weak/denied/offline), S15 (online/offline), S16 (ready/sending/offline/refused), S17 (pending with live countdown/accepted/support/replacement/offline/expired), S18 (expired/rejected) |
| Provider | P01 (live radius slider), P06 (availability switch, offer, at capacity), P07 (live countdown, reject reasons, no longer available, at capacity), P08 (step-by-step status) |
| Admin website | A06 Needs support, A04 Provider review, A12 Emergency & support contacts |
| Dark theme and offline | S03 dark, S12 dark offline, S12 light first-run offline, S17 dark support, P07 dark |

Sample names and figures are invented for the mockups. Support numbers are placeholders (UI-5); "last verified" dates show `[DATE]` until checked (UI-7).

## 11. Logo (UI-6)

A road vanishing to the horizon with an orange location pin above it, on a deep-blue rounded tile: "help, on your road". Original design made for AutoRescue in M1. All files and the size and background rules are in `brand/README.md`. Copies of the SVGs are also in `design-system/assets/Logos/`.

| Need | File (`brand/`) |
|---|---|
| App icon, splash (40 px and up) | `autorescue-mark.svg` |
| Favicon and anything 32 px and below | `autorescue-mark-small.svg` |
| Login, website, admin, promo on light backgrounds | `autorescue-horizontal.svg` |
| The same on dark backgrounds | `autorescue-horizontal-on-dark.svg` |
| Android adaptive icon (foreground + #123C8C background) and Android 13 themed icon | `autorescue-app-icon-foreground.svg`, `autorescue-app-icon-monochrome.svg` |
| Status-bar notification icon | `autorescue-notification-icon.svg` |
| Ready-made PNGs | `png/` |

**Checked (R-3):** 16–72 px on white, the light and dark app backgrounds, brand blue and a dark launcher; round and rounded-square launcher masks; themed icon; status bar. See `brand/logo-check-light-dark-small-sizes.png`. At 16 px the lane dashes turned to noise, so the small mark drops them. The blue horizontal wordmark disappeared on dark backgrounds, so there is a dark-background version. A trademark and Google Play name check is planned for M12 (M12-BRD-01).

## 12. Emergency journey test

See `emergency-journey-test.md`: 22 scenarios under good, weak and no internet; 6 taps confirmed; 3 gaps found and fixed in the mockups.
