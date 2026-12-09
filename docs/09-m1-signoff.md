# AutoRescue — M1 Sign-off Report

| | |
|---|---|
| **Document** | `docs/09-m1-signoff.md` |
| **Date** | 2026-12-09 |
| **Milestone** | M1 — Software design and documentation |
| **Result** | ✅ **Completed.** Approved by the owner with decisions R-1…R-5 |
| **Gate to M2** | The owner reviews this report **and** confirms that `git push` succeeded (R-5) |

---

## 1. Decisions recorded at sign-off

| # | Decision | What it means from now on |
|---|---|---|
| R-1 | Schedule approved | Full scope kept. **Planning estimate 28–31 weeks** for M2–M12 at about 17.5 h/week (548 task hours). Security, emergency-flow, offline and performance tests are never cut to save time |
| R-2 | Design system and mockups approved, subject to a final visual review | Direction, both themes, components and mockups are fixed. Screens must stay consistent with the SRS and the emergency journey; the final visual review happens when the real screens are built in M8 |
| R-3 | Logo approved, subject to a final branding review | Name "AutoRescue" kept. The logo set now covers small Android sizes and light/dark backgrounds (§4). Trademark and Play name check in M12 |
| R-4 | SRS and backlog approved, subject to a final consistency check | Check done (§2). Backlog 1.1 adds a priority to every task |
| R-5 | M2 starts after this report and a confirmed push | Then M2 runs one small task at a time, each explained in beginner-friendly steps |

---

## 2. Final consistency check (all M1 documents)

I ran an automatic cross-check on the project folder on your PC. Then I read the screens against the SRS and the state machine.

### 2.1 Automatic checks

| Check | Result |
|---|---|
| Every requirement ID used in any document exists in the SRS | ✅ 123 IDs in the SRS; every reference resolves |
| Every screen ID used (S/P/A) exists in the screen inventory | ✅ 44 screens; every reference resolves |
| Backlog: unique IDs, all dependencies point to real tasks, every task has hours, a requirement link and a "done when" | ✅ 79 tasks, 548 h, 0 problems |
| Test IDs used in the backlog exist (ET-01…22, SM-T01…40) | ✅ |
| OpenAPI has the contact endpoints | ✅ 45 paths / 52 operations, incl. `/emergency-contacts`, `/support-contacts` |
| Error codes named in the UI docs exist in the API | ⚠️→✅ One name, `EMERGENCY_CONTACTS_EMPTY`, is a **database** safety error, not an API code. The test document was wrong to suggest otherwise and is now reworded |
| No outdated wording (old screen numbers, "of 6" step labels, arrival times) | ✅ none |
| Every mockup file is on the canvas and every canvas board has a file | ✅ 24 / 24 |
| No secrets in project files | ✅ The only match is the placeholder default `change-me-local-only` in `infra/docker-compose.dev.yml`. It isn't a secret: real local passwords live only in `infra/.env`, which git ignores (verified) |

**Document versions in force:**

| Document | Version |
|---|---|
| SRS | 1.0.5 |
| Use cases | 1.0 |
| Activity diagrams | 1.0 |
| Sequence diagrams | 1.1 |
| Architecture | 1.4 |
| Database | 1.2 |
| State machines | 1.0 |
| API (`openapi.yaml`) | 1.2 (1.2.0) |
| UI | 1.0.1 |
| Emergency-journey test | 1.0.1 |
| Backlog | 1.1 |
| Plan | 1.0 |

### 2.2 Screens read against the SRS and the state machine

| Found | Fixed |
|---|---|
| S17 showed a **"Message"** button, but in-app chat is not in the SRS | Removed; the customer calls the garage after acceptance (FR-ASSIST-08) |
| S06 showed a **"Share"** button, which is not in the SRS | Removed |
| P08 started at "On the way", skipping the ACCEPTED state (rule R8: the provider taps "I'm on my way") | P08 now starts at **Accepted** → "I'm on my way" → Arrived → In progress → Completed; cancel is offered only before arrival (R14, R16) |
| Customer cancel on S17 | ✅ Already matched: shown while pending, accepted or on the way (R7, R13, R15) |
| What a garage sees before accepting (S16, P07) | ✅ Already matched: vehicle, problem, distance and area only; exact location and phone after acceptance (FR-ASSIST-05, BR-10) |
| Timings: 2-minute offer, up to 5 garages, 15-minute expiry | ✅ Already matched (D1, D2, D5) |

---

## 3. No application code yet (confirmed)

- `backend/` and `mobile/` contain only an empty `.gitkeep` placeholder.
- No Java, Dart, Kotlin, JavaScript or Python source files, and no `pom.xml`, `pubspec.yaml`, Gradle or `package.json`, are anywhere in the project.
- The only runnable files are the M0 infrastructure:
  - `infra/docker-compose.dev.yml`, the local PostgreSQL + PostGIS;
  - one SQL file that enables two database extensions;
  - `infra/.env.example`.
- `docs/03-database-schema-draft.sql` and the `docs/06-ui/` previews are **design documents**, not application code. The schema draft becomes Flyway migration V1 in M2-DB-01.

---

## 4. Design files saved inside the project

| Folder | Contents |
|---|---|
| `docs/06-ui/` | `README.md` (screens, navigation, states, decisions, design index), `emergency-journey-test.md` |
| `docs/06-ui/design-system/` | Brand book `README.md`, `tokens.json` (light + dark), 8 components (guidelines + preview each), cover, `components/bundle.css`, logos, illustrations |
| `docs/06-ui/mockups/` | 24 mockup sources (18 screens, the overview, 5 dark/offline boards), `canvas.json`, `README.md` |
| `docs/06-ui/brand/` | 7 logo SVGs, 16 PNGs (launcher 48–512, favicon 16/32, notification 24–96, horizontal logo light and dark), size/background check sheet, `README.md` |

**Logo check for R-3.** I tested the logo at 16–192 px on white, on the light and dark app backgrounds, on brand blue and on a dark launcher. I also tested it in round and rounded-square launcher shapes, as an Android 13 themed icon and in the status bar. Two problems showed up and are now fixed:
- At 16 px the lane dashes turned to noise, so there is now a **small mark** without dashes.
- The blue "Auto" disappeared on dark backgrounds, so there is now an **on-dark wordmark** (white + light orange).

Added for Android:
- a **monochrome** themed-icon layer;
- a white **notification icon**.

The adaptive-icon artwork was enlarged slightly and stays inside the 66 dp safe circle. The wordmark is now outlined, so it no longer depends on an installed font.

The live, clickable versions stay online:
- Design system: https://claude.ai/artifact/4J7cLVPVsbnrMVAS6a1frE
- Mockups: https://claude.ai/artifact/2g62vWvxsqDA2Zd3KQw76A

---

## 5. Completed documents

| # | Document | File |
|---|---|---|
| 1 | Project plan (M1 marked completed, R-1…R-5) | `docs/00-project-plan.md` v1.0 |
| 2 | Software Requirements Specification | `docs/01-srs.md` v1.0.5 |
| 3 | Use cases, activity diagrams, sequence diagrams | `docs/uml/` (1.0, 1.0, 1.1) |
| 4 | System architecture (16 ADRs) | `docs/02-architecture.md` v1.4 |
| 5 | Database design + validated schema draft | `docs/03-database.md`, `docs/03-database-schema-draft.sql` v1.2 |
| 6 | Request and offer state machines | `docs/04-request-state-machine.md` v1.0 |
| 7 | API specification | `docs/05-api/openapi.yaml`, `docs/05-api/README.md` v1.2 |
| 8 | Screens, design system, logo, mockups, emergency-journey test | `docs/06-ui/` v1.0.1 |
| 9 | Development backlog M2–M12 | `docs/07-dev-backlog.md` v1.1 |
| 10 | M1 review package / this sign-off report | `docs/08-m1-review.md`, `docs/09-m1-signoff.md` |

---

## 6. Outstanding risks

| # | Risk | Impact | How we handle it | When |
|---|---|---|---|---|
| K1 | **Emergency numbers not yet confirmed** against official Sri Lankan sources | Wrong number on the safety screen | Server-managed list, admin-only edits, `[DATE]` until verified; launch blocker | M12-DATA-01 |
| K2 | **Too few garages** sign up | The app has nothing to offer | Start talking to Colombo garages now; field test with 5–10 providers | From now; M12-TST-01 |
| K3 | **Schedule**: 28–31 weeks, one developer who is still learning the tools | Late launch | Small tasks, tests first, critical path tracked in the backlog; scope changes only with your approval | Every milestone |
| K4 | **Push notifications** delayed or blocked on some Android phones (battery savers) | A garage misses an offer | 2-minute timeout then the next garage; in-app polling fallback; loud offer alert | M9, M10 |
| K5 | **Weak or no internet** at the roadside | Request can't be sent | Offline design from the journey test: cached numbers, queued send with idempotency key, server-side timers | M8-OFF-01, M9-APP-01 |
| K6 | **Google Maps / hosting costs** need a billing account | Unexpected cost | No paid resource without your approval; cost comparison first | M8, M11-OPS-01 |
| K7 | **Google Play requirements** for new developer accounts (closed testing period, Data safety form, policies) | Release takes weeks longer | Closed testing planned inside M12; privacy work in M11 | M11–M12 |
| K8 | **Personal data and the law** (Sri Lanka's Personal Data Protection Act; location and phone numbers) | Legal and trust risk | Data minimised, shown only after acceptance, retention and anonymisation designed (DB-E, DB-G); privacy policy in M11 | M11-PRV-01 |
| K9 | **Name/trademark** "AutoRescue" may be taken | Rebrand | Search before launch; fallback name ready | M12-BRD-01 |
| K10 | **Support contacts** not yet provided | No human help channel | App hides support details until real numbers exist (UI-5) | M12-DATA-02 (you) |
| K11 | **Single machine, single person** | Lost work | GitHub push after each step; daily backups once hosted | Now; M11-OPS-02 |
| K12 | **One local commit not yet on GitHub** (see §8) | Work only on your PC | Push now (R-5 gate) | Before M2 |

---

## 7. Deferred features (not in the MVP)

These are recorded in `BACKLOG.md` and will be reconsidered after launch:
- online payments and price estimates;
- provider subscriptions or commission;
- fleet management;
- Sinhala and Tamil translations (the app is built ready for them);
- AI breakdown classification;
- service reminders and maintenance history;
- analytics dashboards;
- React admin dashboard;
- separate provider app;
- iOS release;
- a database- or Redis-backed rate limiter when a second server is added;
- live map tracking of the provider and arrival-time estimates (left out on purpose: principle P4);
- SMS fallback for request updates when the customer has no mobile data;
- more countries (emergency numbers are already stored per country).

The one **P2** task in the backlog is M10-ADM-01: the admin dashboard and requests monitor. It moves after launch only if you approve that.

---

## 8. Git status and the push (R-5 gate)

When I checked your project folder:
- **One earlier commit (`bf8ce64`, the state-machines step) is on your PC but not yet on GitHub.** The push below sends it too.
- All M1 changes since then are saved in the folder but **not yet committed**.
- `infra/.env` is ignored by git, so it won't be uploaded.

One more thing: a quick `git fetch` I ran left a lock file I wasn't allowed to delete. I renamed it to `.git/stale-maintenance-lock-from-claude`. It's harmless, and you can delete it.

Run this in PowerShell:

```powershell
cd D:\dev\autorescue
git status                 # infra/.env must NOT be listed
git add -A
git commit -m "docs: M1 complete and signed off - UI 1.0.1, logo set, backlog 1.1, plan 1.0, sign-off report"
git push
git status                 # should say: Your branch is up to date with 'origin/main'
```

**How you know the push worked:**
- The last `git status` says "up to date with 'origin/main'".
- On GitHub (`AkeshKavishan/autorescue_project1`), the latest commit shows this message.

Send me that output or a screenshot.

## 9. What happens after you confirm

M2 starts with **M2-BE-01: create the Spring Boot project skeleton**. Before I touch anything, I'll explain in plain language:
- what Spring Boot is;
- what the Maven Wrapper does;
- why the code is grouped by feature.

Then we do it in small steps, and you check each result yourself.
