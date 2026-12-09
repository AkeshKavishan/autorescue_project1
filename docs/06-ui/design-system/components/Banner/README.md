# Banner
An inline message strip at the top of content that explains a condition and, where possible, offers one action.

Types:
- **safety** (`--safety-banner-bg` / `--safety-banner-ink`, warning icon): roadside safety reminders, emergency notes. Contrast 9.9:1 light, 11.4:1 dark.
- **offline** (`--surface-alt` + `--border-control`): no connection; says what still works (cached emergency numbers, saved date) and offers Retry.
- **info** (`--primary-tint`): support contact, tips. Support phone/WhatsApp values come from GET /support-contacts; when the list is empty the banner is hidden (no invented numbers).
- **error** (`--error-tint`): failed actions, with how to recover.
Rules: one banner per screen top; use `role="alert"` for safety/error, `role="status"` for offline/info; short — a bold title (≤5 words) + one sentence.
