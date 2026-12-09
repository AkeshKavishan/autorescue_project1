# BottomNav
The persistent five-tab bar: customers get Home, Requests (S20), Vehicles (S10), Alerts (S21), Profile (S22); providers get Dashboard (P06), Jobs (P09), Business (P10), Alerts, Profile. Visitors see only Home and Sign in.

Rules: 72px tall with `--elevation-2`; icon + label always; active tab = `--primary` text + `--primary-tint` pill with filled icon; unread Alerts show a count badge. Emergency is NOT a tab: it is the big orange button on Home (S03), so it is never confused with navigation. Hidden on the emergency flow (S12–S16) and active request/job screens (S17, P07, P08), where a sticky action bar takes its place.
Consumer provides: tab list (icon, label, route), the active route, badge counts.
