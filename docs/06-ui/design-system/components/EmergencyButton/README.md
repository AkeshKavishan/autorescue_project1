# EmergencyButton
The only safety-orange fill in AutoRescue: used for the Emergency assistance entry point and for calling an official emergency number.

Variants:
- **Primary emergency** (`--emergency` fill, `--on-emergency` text, `--emergency-height` 64px, `--radius-xl`): the Home "Emergency assistance" button (S03) and the S12 safety screen's "I'm safe, continue" button.
- **Call** (outlined `--emergency`): one per official number (Police, Ambulance, Fire).
- **Contact row**: number in `title-lg` orange, name, a *Last verified* caption, and a 48px round call button.

Rules:
- In dark theme the fill becomes `#FB923C` with DARK text (`--on-emergency` = `#0B1220`, 8.3:1). Never white text on the dark-theme orange.
- Emergency numbers come from the server list (GET /emergency-contacts), cached for offline use, with a bundled fallback. Never hard-code a number in a screen.
- Calling opens the phone dialler (`tel:`), it never auto-dials.
- At most one primary emergency button per screen. Always icon + text.
Consumer provides: label, sub-label, icon, the contact record (name, number, last-verified date).
