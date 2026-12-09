# AutoRescue — Backlog (NOT in the current MVP)

New ideas go here instead of into the MVP. Review this list after MVP-B ships.

## Assistance
- Customer confirmation of job completion (SM-4)
- Limit on simultaneous active jobs per provider (if needed; database decision DB-A)
- Split operating hours per day (e.g. lunch break; DB-B)
- Broadcast a request to several providers at once (first-to-accept wins)
- Live provider tracking after acceptance
- Real ETA using a routing/traffic API
- Polygon service areas (`service_areas` table)

## Accounts & trust
- Two-factor authentication for admin accounts (first security upgrade after MVP; architecture §5.9)
- Full terms-acceptance history table (`terms_acceptances`)
- Phone number OTP verification
- Users reporting reviews (`review_reports`)
- Complaints workflow (MVP: support email)
- Multiple staff accounts per provider
- One account holding several roles

## Business
- Online payments, price estimates
- Provider subscriptions / commission
- Fleet management

## Infrastructure
- Database- or Redis-backed rate limiter when a second server is added (architecture §5.8)

## Product
- Live map tracking of the provider and arrival-time estimates (left out of the MVP on purpose: no ETAs, principle P4)
- SMS fallback for request updates when the customer has no mobile data (from the emergency-journey test)
- Extra countries: emergency numbers are already per country (UI-7)
- Sinhala and Tamil translations (strings already go through Flutter localization)
- AI breakdown classification
- Service reminders, maintenance history
- Analytics dashboards
- React admin dashboard (reusing the admin services)
- Separate provider app
- iOS release
