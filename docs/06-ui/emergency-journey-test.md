# AutoRescue: Emergency Journey Test (design stage)

| | |
|---|---|
| **Document** | `docs/06-ui/emergency-journey-test.md` |
| **Version** | 1.0.1, approved at M1 sign-off |
| **Date** | 2026-12-09 |
| **Tests** | Mockups (canvas "AutoRescue App Mockups (M1)"), design system v1.0, SRS v1.0.5, API v1.2, state machine v1.0 |
| **Repeated in** | M8 (Flutter build: real devices + network throttling) and M12 (pre-launch) — the same IDs become manual test cases |

> **What this is.** A walk-through of the emergency journey, screen by screen, under good, weak and no internet, using the clickable mockups and the approved rules. A design test can't prove the code works. It proves that **every situation has a designed answer** before coding starts. Each row says where to see it (mockup + Tweak) and which requirement it serves.

---

## 1. Tap count (NFR-USE-01: 6 taps or fewer)

| Tap | Screen | Action | Checked in mockup |
|---|---|---|---|
| 1 | S03 Home | "Emergency assistance" | ✅ |
| 2 | S12 Safety (kept separate, UI-3) | "I'm safe, continue" | ✅ |
| — | S13 | Vehicle pre-selected (one saved vehicle) | ✅ |
| 3 | S13 | Tap the problem (goes straight to the next step) | ✅ |
| 4 | S14 | "Confirm location" | ✅ |
| 5 | S15 | Tap a garage | ✅ |
| 6 | S16 | "Send request" | ✅ |

**Result: 6 taps — PASS.** Calling an emergency number from Home takes **2 taps** (Home → Safety → Call), and from every emergency-flow screen **2 taps** (the orange emergency icon in the top bar → Call).

---

## 2. Network conditions tested

| Code | Condition | How it will be simulated in M8 |
|---|---|---|
| N1 | Good 4G | Normal |
| N2 | Weak / slow (2G-like: ~250 kbps, 800 ms latency, some loss) | Android emulator network profile "EDGE" + device test in a weak area |
| N3 | Drops for 30 s – 5 min in the middle of a step | Airplane mode on/off |
| N4 | No internet at all, cached data present | Airplane mode after one normal launch |
| N5 | No internet, **never** online since install | Fresh install with network blocked |
| G1 | GPS weak (> 100 m accuracy) / G2 GPS off or permission denied | Emulator location tools / device settings |

---

## 3. Scenarios

Result key: **PASS** = designed answer exists and is shown in the mockups · **PASS (rule)** = designed in docs/API, not visible in a static mockup · **FIXED** = gap found during this test and fixed today.

| ID | Condition | What the person does | Designed behaviour | Where to see it | Req. | Result |
|---|---|---|---|---|---|---|
| ET-01 | N1 | Full journey, one vehicle | 6 taps; S17 shows countdown, "Garage 2 of up to 5", then provider + Call | S03→S17 (Play) | FR-ASSIST-01…11 | PASS |
| ET-02 | N4 | Opens emergency flow offline | S12 shows "No internet" banner; numbers come from the phone's saved list with its date; Call works (a phone call needs no data) | S12, Connection = offline-cached; board "S12 · dark · offline" | NFR-REL-04, FR-ASSIST-16 | PASS |
| ET-03 | N5 | First use with no internet ever | Numbers from the list **built into the app**, labelled as such | S12, Connection = offline-first-run | NFR-REL-04 | PASS |
| ET-04 | N4 | Continues past safety while offline | S13 works offline (problem list cached). S14 map can't load: uses GPS position + landmark field | S14, GPS = offline | NFR-REL-03 | **FIXED** (offline state added to S14) |
| ET-05 | N4 | Needs a garage list while offline | S15 shows the **last search** marked possibly out of date, with Call buttons; refreshes on reconnect | S15, Connection = offline | NFR-REL-03, P3 | **FIXED** (offline state added to S15) |
| ET-06 | N3 / N4 | Taps "Send request" without signal | "Waiting to send…", sent automatically on reconnect; emergency numbers link stays visible; the same `Idempotency-Key` is reused on every retry, so no duplicate request | S16, State = offline | FR-ASSIST-13, API §7 | PASS |
| ET-07 | N2 | Slow network everywhere | Skeleton rows (never blank), inputs kept, Retry on failure; request ~10 s timeout then automatic retry | S05, State = loading | NFR-REL-03 | PASS |
| ET-08 | N3 | Signal drops while waiting (S17) | "Reconnecting… last update 1 min ago. Your request is still active on our side." Offers keep moving on the server; on reconnect the app re-reads the request and **resyncs the countdown from the server's `expiresAt`** | S17, State = offline | FR-ASSIST-08, arch §5 | PASS |
| ET-09 | N1 | Customer offline when a garage accepts | Push notification + status on reconnect; the garage gets the customer's phone after accepting and can call | S17 accepted, P08 | FR-NOTIF-01, FR-ASSIST-06 | PASS (rule) |
| ET-10 | — | Garage's phone is offline when offered | Attempt times out after 2 min on the **server** (does not depend on either phone); next garage is asked, up to 5; customer sees "Garage 3 of up to 5" | S17 pending (live countdown) | D1, D2, D5 | PASS |
| ET-11 | — | Nobody accepts in 15 min, or all reject | S18 explains it plainly and offers: try again, wider area, call a garage directly, emergency numbers | S18, Reason = expired / rejected | FR-ASSIST-14 | PASS |
| ET-12 | — | Garage suspended mid-job | Customer: "We're finding you a new garage" (replacement request, nothing to do). Support queue gets an item; both apps show "Support is handling this job" | S17 replacement / support; A06; P08 support | SM-1, FR-ADMIN-09 | PASS |
| ET-13 | — | App closed or phone restarted during a request | Home shows the active-request banner; tapping it opens S17 | S03, State = active-request | FR-ASSIST-15 | PASS |
| ET-14 | G1 | GPS weak | Larger accuracy circle, amber hint "about 300 m", landmark field | S14, GPS = weak | FR-DISC-02 | PASS |
| ET-15 | G2 | Location off / denied | Red hint + Open settings; the person can still move the map by hand | S14, GPS = denied | FR-DISC-02 | PASS |
| ET-16 | Night | Dark theme | Emergency orange becomes #FB923C with **dark** text (8.3:1); warning banners dark brown with light text (11.4:1); all pairs WCAG AA | Boards on "Dark theme and offline" | UI-4, NFR-ACC-01 | PASS |
| ET-17 | — | Screen reader (TalkBack) | Call buttons say "Call Police emergency, 119"; countdown is a timer announced every 30 s, not every second; icons have labels | Mockup markup (aria-labels) | NFR-ACC-01 | PASS (rule) — verify in M8 |
| ET-18 | — | Font size 200% | Text wraps, nothing cut off; scrolling content area with fixed action bar | All phone screens | NFR-USE-02 | PASS (rule) — verify in M8 |
| ET-19 | — | Admin enters a bad number or removes the last one | Refused by A12 form validation and, as a last line of defence, by a database trigger (the database error EMERGENCY_CONTACTS_EMPTY, shown in A12 as a plain message; it is not an API error code because only the admin website edits contacts); the app also ignores an empty or invalid list and keeps its last good copy | A12 edit form (error shown) | UI-7, FR-ADMIN-10 | PASS |
| ET-20 | — | Support contacts not yet provided | No number is shown; banner text says contact details come later; app hides support details while the list is empty | A12 empty state, S17 support | UI-5 | PASS |
| ET-21 | — | One request already open | Second send refused with `ACTIVE_REQUEST_EXISTS` → "You already have an open request · See it" | S16, State = refused | BR-09 | PASS |
| ET-22 | — | Arrival time questions | No arrival times anywhere, distances say "approx." | S05, S15, S17 | P4, FR-DISC-09 | **FIXED** (ETAs removed from S15 and S17 during this test) |

---

## 4. Findings and actions

| # | Finding | Action | Status |
|---|---|---|---|
| F1 | S14 needed a "no map tiles" state for offline use | Added GPS = offline state | Done (mockups) |
| F2 | S15 had no offline answer | Added "last search" offline state with Call buttons | Done (mockups) |
| F3 | Mockups showed estimated arrival times, against principle P4 | Removed; distance only | Done (mockups) |
| F4 | The app must cache: emergency list, last search results, problem types, saved vehicles, last known request state | Backlog item M8-OFF-01 (offline cache) | In backlog |
| F5 | Real-device network tests are needed | Backlog items M8-TST-03 / M12-TST-02 use the IDs above | In backlog |
| F6 | Icons depend on a web font; it must be **bundled in the app** so icons work offline | Flutter: use the bundled Material Symbols package, never a network font | In backlog (M8-UI-01) |

**Overall: 22 scenarios, 22 with a designed answer (3 fixed during this test). No blocker for M2.**
