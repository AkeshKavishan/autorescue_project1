# AutoRescue

AutoRescue helps stranded drivers in Sri Lanka find a nearby garage or mechanic and get help fast. The design has one job: stay calm, clear and quick when the person using it is stressed, on a roadside, often in bright sun or at night, with a weak signal.

Status: **v1.0, approved at M1 sign-off** (December 2026), subject to a final visual review during M8. Decisions UI-1 to UI-7 approved. Source of truth for the Flutter app (M8+), the Thymeleaf admin and promo material. A copy of every file lives in the repo at `docs/06-ui/design-system/`.

## 1. Principles

1. **Safety before service.** The safety screen (S12) always comes before the help request; emergency numbers are reachable from every screen in two taps or fewer.
2. **One clear next step.** Each screen has one primary button. Words over icons: every icon has a label.
3. **Calm, not alarming.** Deep blue carries the app; safety orange appears only where it means "emergency". If everything is orange, nothing is.
4. **Works on a bad day.** Large targets (48px+, 64px for emergency), 16px body text, offline states that say what still works.
5. **Honest status.** Show what is happening now, what happens next and how long it takes (countdown, attempt 2 of 5).

## 2. Colour

Light is the default theme; the user can pick Light, Dark or System in Profile → Appearance (FR-USER-05). Every text pair below is verified at WCAG AA (4.5:1 text, 3:1 large text, icons and control borders) in both themes.

| Role | Token | Light | Dark | Use |
| --- | --- | --- | --- | --- |
| Brand | `primary` / `on-primary` | #123C8C / #FFFFFF (10.2:1) | #7EA6F2 / #0B1220 (7.7:1) | Primary buttons, active tab, links |
| Emergency | `emergency` / `on-emergency` | #C2410C / #FFFFFF (5.2:1) | #FB923C / #0B1220 (8.3:1) | Get help, call buttons, SOS tab — nothing else |
| Accent | `accent` | #EA580C | #FB923C | Icons, logo pin, map pin, progress (not body text on white) |
| Ground | `bg`, `surface`, `surface-alt` | #F8FAFC, #FFFFFF, #F1F5F9 | #0B1220, #111A2E, #1A2540 | Page, cards, pressed/bands |
| Text | `ink`, `ink-muted` | #0F172A, #475569 | #E2E8F0, #94A3B8 | Main and secondary text |
| States | `success`, `warning`, `error` (+ `-tint`) | #15803D, #B45309, #B91C1C | #4ADE80, #FBBF24, #F87171 | Status chips, banners, validation |
| Safety banner | `safety-banner-bg` / `-ink` | #FFEDD5 / #7C2D12 (9.9:1) | #3B1D0A / #FED7AA (11.4:1) | Roadside safety and offline-emergency notes |
| Focus | `focus` | #2563EB | #93C5FD | 2px focus ring on all controls |

Rules
- **Dark-theme emergency:** the orange gets lighter (#FB923C) and its text turns dark (#0B1220). Never put white text on the dark-theme orange (2.2:1). Warnings in dark use the dark-brown banner with light text, not orange text on black.
- Never show a state by colour alone: chips carry an icon and a word.
- Blue vs orange is the main contrast pair; it is also safe for the common red–green colour-vision deficiencies.

## 3. Typography

Family: **Noto Sans** (Google Fonts, free), with Noto Sans Sinhala and Noto Sans Tamil in the same stack so English, සිංහල and தமிழ் look like one family when translations arrive. Fallback: Roboto, then the system sans.

| Style | Size / line | Weight | Use |
| --- | --- | --- | --- |
| `display` | 32 / 40 | 700 | Countdown time, splash, empty-state headline |
| `title-lg` | 24 / 32 | 700 | Screen titles |
| `title` | 20 / 28 | 600 | Section headers |
| `title-sm` | 18 / 26 | 600 | Provider name, dialog title |
| `body` | 16 / 24 | 400 | All reading text and instructions — the minimum for instructions |
| `body-sm` | 14 / 20 | 400 | Distance, address, timestamps |
| `button` | 16 / 24 | 600 | Button labels, sentence case |
| `label` | 14 / 20 | 600 | Field labels, chips, tab labels |
| `caption` | 12 / 16 | 400 | "Last verified" and legal lines only |

Support Android font scaling up to 200%: text wraps, nothing is clipped, buttons grow taller.

## 4. Spacing, layout and responsive rules

4-point grid: `space-1` 4 · `space-2` 8 · `space-3` 12 · `space-4` 16 · `space-6` 24 · `space-8` 32 · `space-12` 48.

- **Phone (< 600dp):** 16px side margins, single column, sticky bottom action bar for the main action on flow screens.
- **Tablet / large phone landscape (600–840dp):** 24px margins, content max width 600px centred; search results can show list + map side by side above 840dp.
- **Admin web (Thymeleaf):** 1200px max, 240px left navigation, 24px gutters, tables with 48px rows.
- Touch targets ≥ 48×48 (`touch-min`); emergency buttons 64px tall (`emergency-height`); 8px minimum gap between targets.
- Radius: 8 fields/chips, 12 buttons/banners, 16 cards/sheets, 24 emergency button/illustrations, full for avatars and pills.
- Elevation: `elevation-1` cards; `elevation-2` bars and sheets. Dark theme uses lighter surfaces, not stronger shadows, to show depth.

## 5. Components

Button · EmergencyButton (with emergency contact row) · ProviderCard · TextField · StatusChip · Banner (safety, offline, info, error) · Countdown · BottomNav. Each has guidelines and a live preview under Components; all styles live in `components/bundle.css` and use only tokens. More (map sheet, rating stars, stepper, dialogs, admin table) are specified in `docs/06-ui/README.md` and will be added as they are built in M8.

## 6. Iconography and illustration

- **Icons:** Material Symbols Rounded (Apache 2.0), 24px, weight 400; filled variant only for the active tab and for state icons in chips. Key icons: `sos`, `call`, `garage`, `build`, `near_me`, `tire_repair`, `battery_alert`, `local_shipping` (towing), `wifi_off`, `support_agent`.
- **Illustrations:** flat, geometric, two or three brand colours on a tint ground with 24px corners (see assets → Illustrations). No people's faces, no crash scenes, nothing that frightens. Each has alt text describing its meaning.

## 7. Logo

The mark is a road vanishing toward the horizon with an orange location pin above it, on a deep-blue rounded tile: "help, on your road". The wordmark is Noto Sans Bold converted to outlines, so it needs no font.

| File | Use |
| --- | --- |
| `autorescue-mark.svg` | App icon, splash, social avatar: 40 px and up |
| `autorescue-mark-small.svg` | 32 px and below (favicon, small UI): no lane dashes, which turn to noise when small |
| `autorescue-horizontal.svg` | Login/registration header, website, admin header, promo, on **light** backgrounds |
| `autorescue-horizontal-on-dark.svg` | The same on **dark** backgrounds: "Auto" white, "Rescue" #FB923C |
| `autorescue-app-icon-foreground.svg` | Android adaptive-icon foreground, inside the 66 dp safe circle; background layer = `primary` #123C8C |
| `autorescue-app-icon-monochrome.svg` | Android 13+ themed-icon layer (one colour; the system tints it) |
| `autorescue-notification-icon.svg` | Status-bar notification icon: white silhouette on transparent |

Checked at 16, 20, 24, 32, 48 and 72 px on white, the light and dark app backgrounds, brand blue and a dark launcher; in round and rounded-square launcher masks; as a themed icon; and in the status bar.

- **Clear space:** at least the pin's diameter on all sides. **Minimum size:** 16 px (small mark), 120 px wide (horizontal logo).
- Don't: recolour the pin blue, stretch, add shadows or gradients, or use the light-background horizontal logo on a dark background.
- Status: original design created for AutoRescue in M1; approved subject to final branding review. A trademark search in Sri Lanka and a Google Play name check come before launch (M12-BRD-01).

## 8. Voice and writing

Plain, short, kind. Speak to a stressed driver: "Move to a safe place away from traffic." not "Ensure personal safety compliance". Verbs first on buttons ("Call 119", "Send request"). Sentence case everywhere. Numbers as digits. Say what happens next. Never blame ("We couldn't reach the garage" not "Your request failed"). English first; Sinhala and Tamil planned (strings externalised from day one).

## 9. Emergency and support content (UI-5, UI-7)

- Emergency numbers are **server-managed** (GET `/api/v1/emergency-contacts`: name, number, description, source, last-verified date), admin-edited and audited (A12), cached on the phone and backed by a bundled list, so they work with no internet. The list can never be empty.
- Starter values for Sri Lanka (Police 119, Ambulance Suwa Seriya 1990, Fire 110) must be checked against official Sri Lankan sources before launch.
- Support phone and WhatsApp are **placeholders**: no number is shown until the owner provides the real support details; the support banner is hidden while GET `/api/v1/support-contacts` is empty.

## 10. Accessibility checklist

Contrast verified for all token pairs in both themes · 48px targets · labels on every icon button (`aria-label` / Flutter `Semantics`) · focus ring visible · no colour-only meaning · font scaling to 200% · screen-reader order follows visual order · timers announced sparingly · reduce-motion respected (no animation is needed to understand a state).
