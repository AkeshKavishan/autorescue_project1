# Button
The standard action control: one primary button per screen, secondary and text buttons for the rest.

- **Primary** (`--primary` fill, `--on-primary` text): the one main action (Search, Send request, Accept).
- **Secondary** (outlined `--primary`): alternatives (Edit, View details).
- **Text**: low-priority (Skip, Learn more). Still 48px tall.
- **Danger** (outlined `--error`): Cancel request, Reject offer, Delete account — always followed by a confirm dialog.
- **Disabled**: `--surface-alt` ground, `--ink-muted` text; explain why nearby (helper text).

Rules: height `--button-height` (52px), radius `--radius-md`, label style `button` in sentence case, verb first. Never use orange for a normal button — orange is reserved for EmergencyButton.
Consumer provides: label, optional leading icon (Material Symbols Rounded name), the onPress action and the disabled reason.
