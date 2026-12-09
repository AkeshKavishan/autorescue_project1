# ProviderCard
One garage or mechanic in a search result list (S05), emergency provider list (S15) or map sheet: name, distance, rating, open status, services, and two actions.

Anatomy: avatar tile (`--primary-tint` with a garage icon or the provider photo), name in `title-sm`, meta row in `body-sm` `--ink-muted` (distance, rating with review count, open status chip), service list, actions (secondary Call, primary Request help).
Rules: the whole card is tappable (opens S06 details); actions stay 48px tall; show distance first (that is what stranded drivers scan); a closed provider shows a neutral "Closed" chip and keeps Call but disables Request help with helper text. Phone numbers are shown per SRS Q6.
Consumer provides: provider name, distance (km, 1 decimal), rating + count (hide when 0 reviews; show "New"), open state, service names, phone.
