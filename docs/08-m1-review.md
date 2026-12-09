# AutoRescue — M1 Review Package (final approval)

| | |
|---|---|
| **Document** | `docs/08-m1-review.md` |
| **Date** | 2026-12-09 |
| **Milestone** | M1 — Software design and documentation |
| **Status** | All 10 steps delivered. **Waiting for your final approval.** No application code has been written |

> **What I need from you:** review this page, click through the mockups, then answer the five questions in §5. After your approval, M2 (backend foundation) starts with task M2-BE-01.

---

## 1. Deliverables

| Step | Deliverable | File(s) | Version | Status |
|---|---|---|---|---|
| 1 | Software Requirements Specification | `docs/01-srs.md` | 1.0.5 | 1.0.4 approved; 1.0.5 adds the approved UI-4/5/7 items (FR-ADMIN-10, FR-USER-05, NFR-REL-04, FR-ASSIST-16 clarified) |
| 2 | Use-case model | `docs/uml/use-cases.md` | 1.0 | ✅ Approved |
| 3 | Activity diagrams | `docs/uml/activity-diagrams.md` | 1.0 | ✅ Approved |
| 4 | Sequence diagrams (incl. outbox) | `docs/uml/sequence-diagrams.md` | 1.1 | ✅ Approved |
| 5 | System architecture (16 ADRs) | `docs/02-architecture.md` | 1.4 | ✅ Approved (1.4 = UI-7 contacts in the catalog module) |
| 6 | Database design + validated schema | `docs/03-database.md`, `docs/03-database-schema-draft.sql` | 1.2 | ✅ Approved (1.2 = emergency and support contacts tables) |
| 7 | API specification (OpenAPI 3.1) | `docs/05-api/openapi.yaml`, `docs/05-api/README.md` | 1.2 | ✅ Approved (1.2 = 2 public contact endpoints) |
| 8 | Request and offer state machines | `docs/04-request-state-machine.md` | 1.0 | ✅ Approved |
| 9 | Screens, design system, logo, mockups, emergency-journey test | `docs/06-ui/` | 1.0 | 🔎 **For approval now** |
| 10 | Development backlog M2–M12 | `docs/07-dev-backlog.md` | 1.0 | 🔎 **For approval now** |

**Online, clickable:**
- Design system: "AutoRescue Design System": https://claude.ai/artifact/4J7cLVPVsbnrMVAS6a1frE
- Mockups: "AutoRescue App Mockups (M1)": https://claude.ai/artifact/2g62vWvxsqDA2Zd3KQw76A (start on the Overview page, press Play)

Copies of every design file are in `docs/06-ui/` (`design-system/`, `mockups/`, `brand/`).

---

## 2. Your UI decisions and where they are applied

| # | Your decision | Done |
|---|---|---|
| UI-1 | Deep blue + safety orange; clean, accessible | Palette in `design-system/tokens.json`; orange used only for emergency actions |
| UI-2 | Clickable mockups + complete design-system document, saved in `docs/06-ui/` | 18 mockups + 5 dark/offline boards; brand book with colours, type, components, icons, spacing, responsive rules, light/dark, reusable components |
| UI-3 | Safety screen separate; short steps; clear Continue; emergency contacts easy to reach | S12: 4 one-line steps, "I'm safe, continue", 119 / 1990 / 110 on the same screen; an emergency icon in every emergency-flow top bar (2 taps to call) |
| UI-4 | Light default + dark; user choice; verified contrast, especially emergency and warnings in dark | Every text pair checked at WCAG AA in both themes; dark orange uses dark text (8.3:1); dark warning banner 11.4:1; S22 Appearance: Light / Dark / System |
| UI-5 | Phone + WhatsApp support, configurable, **no invented numbers** | Support contacts table starts empty; A12 empty state; app hides support details while empty; mockups show "[added before launch]" |
| UI-6 | Keep "AutoRescue"; simple professional logo | Mark, horizontal logo, Android adaptive-icon foreground (SVG), PNG icons 48–512 px |
| UI-7 | Server-managed, admin-only, audited, public API, cached offline, never empty or invalid, verified before launch, multi-country | Database 1.2, API 1.2, SRS 1.0.5, architecture 1.4, admin page A12, bundled + cached list in the app; "last verified" stays `[DATE]` until checked |

---

## 3. How it was checked

| Check | Result |
|---|---|
| Database schema tests (real PostgreSQL + PostGIS, incl. two-session races) | 47 + 9 UI-7 checks pass |
| OpenAPI lint (redocly) | Valid, 0 warnings; 45 paths / 52 operations |
| Mermaid diagrams | All render (automated check) |
| Colour contrast, light and dark | All token pairs pass WCAG AA |
| Emergency tap count | 6 taps (target ≤ 6) |
| Emergency-journey test (good, weak and no internet) | 22 scenarios, each with a designed answer; **3 gaps found and fixed** (S14 offline map, S15 offline list, arrival times removed) |
| Mockups render | Overview, S12 (light and dark offline), S17 (live countdown) and A12 opened and checked |
| Cross-document consistency | Screen IDs, requirement IDs and error codes in the UI and backlog all exist in the SRS and API |

---

## 4. Things I want you to know (honest list)

1. **The schedule estimate grew.** Broken into 79 tasks, M2–M12 is about **548 hours ≈ 31 weeks at 17.5 h/week** (27 weeks at 20 h/week), against the plan's 21–26 weeks. The biggest reasons are the test suites (database, 40 state-machine tests) and the two-theme, offline-ready app. See question R-1.
2. **Emergency numbers are not yet officially verified.** 119, 1990 and 110 are seeded from the sources found, which disagree in places. Verifying them is a launch blocker (task M12-DATA-01).
3. **Support numbers are empty on purpose** until you provide them (M12-DATA-02).
4. **Logo:** it's an original design, but a trademark and Google Play name check for "AutoRescue" hasn't been done yet (M12-BRD-01).
5. **Mockup limits:**
   - Maps in the mockups are drawn shapes, not Google Maps.
   - Names and figures are sample data.
   - The mockup files open in the canvas, not as plain web pages.
6. **SRS 1.0.5** only adds what you approved in UI-4/5/7, but it is a new version, so it's listed for your approval.

---

## 5. Questions for final approval

| # | Question | Options | My recommendation |
|---|---|---|---|
| **R-1** | Schedule | (a) Keep the full scope and update the plan to about **28–31 weeks** · (b) Move password reset, the performance test and two admin pages (A02, A08) to after launch, about −3 weeks · (c) Your own cut | **(a)**: the extra time is mostly tests that protect the emergency flow |
| **R-2** | Design system and mockups | Approve as is / approve with changes (comment on the canvas or tell me) | Approve; small visual changes can still happen in M8 |
| **R-3** | Logo | Approve / ask for another option | Approve, with the M12 name check |
| **R-4** | SRS 1.0.5 and backlog 1.0 | Approve / changes | Approve |
| **R-5** | Start M2 | Yes, start with M2-BE-01 / wait | Yes, after you commit and push this package |

---

## 6. How to review (about 45 minutes)

1. Open the **mockups** link → **Overview** → click "1 Home: Emergency assistance" → **Play** through to Status (6 taps).
2. On S12, S16 and S17 open **Tweaks** and try Theme = dark, Connection/State = offline, support, replacement.
3. Look at the **Dark theme and offline** page.
4. Open the **design system** link: colours (switch to dark), typography, components, logos.
5. Skim `docs/06-ui/emergency-journey-test.md` and `docs/07-dev-backlog.md` (Summary and "Things only you can do").
6. Answer R-1…R-5.

## 7. Commit and push (you run this in PowerShell)

```powershell
cd D:\dev\autorescue
git status            # infra/.env must NOT be listed
git add -A
git commit -m "docs: M1 complete - UI v1.0, design system, mockups, emergency-journey test, backlog M2-M12, SRS 1.0.5, arch 1.4, DB 1.2, API 1.2"
git push
```
