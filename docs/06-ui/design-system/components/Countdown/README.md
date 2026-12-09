# Countdown
A ring timer that shows how long the current garage has to accept (default 2 minutes, server-configurable).

Rules: ring stroke `--primary`, turns `--warning` under 30 s; time in `display` with tabular numerals; always say what happens next ("we'll ask the next nearest garage", attempt n of max). Screen readers announce at 60 s, 30 s and on change of provider (not every second). The server is the source of truth: on reconnect, re-sync the remaining time instead of trusting the local clock.
Consumer provides: total seconds, remaining seconds, provider name, attempt number and max attempts.
