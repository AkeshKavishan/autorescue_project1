# StatusChip
A small pill that shows a request, offer or verification state with an icon AND a word — never colour alone.

Mapping (request states from docs/04-request-state-machine.md):
- info (`--primary-tint`/`--primary`): PENDING, SEARCHING, OFFERED (to provider).
- warning: WAITING for provider reply, pending verification, expiring soon.
- success: ACCEPTED, IN_PROGRESS, COMPLETED, APPROVED.
- error: REJECTED, CANCELLED, SUSPENDED.
- neutral: EXPIRED, CLOSED, NO_PROVIDER.
Consumer provides: state code → label + icon from the table above; labels are translated, codes are not shown to users.
