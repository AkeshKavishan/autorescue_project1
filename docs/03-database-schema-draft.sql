-- =====================================================================
-- AutoRescue database schema, DESIGN DRAFT (M1 step 6)
-- Purpose: validate the design in docs/03-database.md.
-- In M2-M10 this is split into Flyway migrations (V1, V2, ...).
-- Target: PostgreSQL 17 + PostGIS 3.5 (also valid on PostgreSQL 15/16).
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS citext;

-- ---------------------------------------------------------------------
-- 1. Identity & accounts (module: user, auth)
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id                 uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    role               varchar(16)  NOT NULL CHECK (role IN ('CUSTOMER','PROVIDER','ADMIN')),
    status             varchar(16)  NOT NULL DEFAULT 'ACTIVE'
                                    CHECK (status IN ('ACTIVE','SUSPENDED','DELETED')),
    full_name          varchar(120) NOT NULL,
    email              citext       NOT NULL,
    phone              varchar(20),            -- NULL only after account deletion
    password_hash      varchar(100) NOT NULL,
    token_version      integer      NOT NULL DEFAULT 0 CHECK (token_version >= 0),
    country_code       char(2)      NOT NULL DEFAULT 'LK',
    locale             varchar(10)  NOT NULL DEFAULT 'en',
    age_confirmed      boolean      NOT NULL CHECK (age_confirmed),
    terms_version      varchar(20)  NOT NULL,
    terms_accepted_at  timestamptz  NOT NULL,
    suspended_reason   varchar(500),
    last_login_at      timestamptz,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    deleted_at         timestamptz,
    CONSTRAINT ux_users_email UNIQUE (email),
    CONSTRAINT ck_users_deleted CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL)),
    CONSTRAINT ck_users_phone   CHECK (status = 'DELETED' OR phone IS NOT NULL)
);

CREATE TABLE refresh_tokens (
    id             uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        uuid        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    family_id      uuid        NOT NULL,
    token_hash     char(64)    NOT NULL,
    issued_at      timestamptz NOT NULL DEFAULT now(),
    expires_at     timestamptz NOT NULL,
    used_at        timestamptz,
    revoked_at     timestamptz,
    revoke_reason  varchar(30) CHECK (revoke_reason IN
                     ('LOGOUT','ROTATED','REUSE_DETECTED','PASSWORD_CHANGED','SUSPENDED','DELETED','EXPIRED')),
    CONSTRAINT ux_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT ck_refresh_tokens_expiry CHECK (expires_at > issued_at)
);
CREATE INDEX ix_refresh_tokens_user_active ON refresh_tokens (user_id) WHERE revoked_at IS NULL;

CREATE TABLE password_reset_tokens (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash  char(64)    NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    expires_at  timestamptz NOT NULL,
    used_at     timestamptz,
    CONSTRAINT ux_password_reset_tokens_hash UNIQUE (token_hash),
    CONSTRAINT ck_password_reset_expiry CHECK (expires_at > created_at)
);
CREATE INDEX ix_password_reset_tokens_user ON password_reset_tokens (user_id);

-- ---------------------------------------------------------------------
-- 2. Catalogue (module: catalog)
-- ---------------------------------------------------------------------
CREATE TABLE vehicle_categories (
    id          smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        varchar(30)  NOT NULL UNIQUE,
    name        varchar(60)  NOT NULL,
    active      boolean      NOT NULL DEFAULT true,
    sort_order  smallint     NOT NULL DEFAULT 0
);

CREATE TABLE fuel_types (
    id          smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        varchar(30)  NOT NULL UNIQUE,
    name        varchar(60)  NOT NULL,
    active      boolean      NOT NULL DEFAULT true,
    sort_order  smallint     NOT NULL DEFAULT 0
);

CREATE TABLE vehicle_brands (
    id      integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name    varchar(60) NOT NULL,
    active  boolean     NOT NULL DEFAULT true,
    CONSTRAINT ux_vehicle_brands_name UNIQUE (name)
);

CREATE TABLE vehicle_models (
    id           integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    brand_id     integer     NOT NULL REFERENCES vehicle_brands(id) ON DELETE RESTRICT,
    category_id  smallint    REFERENCES vehicle_categories(id) ON DELETE RESTRICT,
    name         varchar(80) NOT NULL,
    active       boolean     NOT NULL DEFAULT true,
    CONSTRAINT ux_vehicle_models_brand_name UNIQUE (brand_id, name)
);

CREATE TABLE services (
    id           smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         varchar(40)  NOT NULL UNIQUE,
    name         varchar(80)  NOT NULL,
    is_roadside  boolean      NOT NULL DEFAULT false,
    active       boolean      NOT NULL DEFAULT true,
    sort_order   smallint     NOT NULL DEFAULT 0
);

CREATE TABLE problem_types (
    id            smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          varchar(40) NOT NULL UNIQUE,
    name          varchar(80) NOT NULL,
    is_emergency  boolean     NOT NULL DEFAULT true,
    active        boolean     NOT NULL DEFAULT true,
    sort_order    smallint    NOT NULL DEFAULT 0
);

CREATE TABLE problem_type_services (
    problem_type_id  smallint NOT NULL REFERENCES problem_types(id) ON DELETE CASCADE,
    service_id       smallint NOT NULL REFERENCES services(id)      ON DELETE RESTRICT,
    PRIMARY KEY (problem_type_id, service_id)
);

-- ---------------------------------------------------------------------
-- 3. Vehicles (module: vehicle)
-- ---------------------------------------------------------------------
CREATE TABLE vehicles (
    id                   uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_user_id        uuid         NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    category_id          smallint     NOT NULL REFERENCES vehicle_categories(id) ON DELETE RESTRICT,
    fuel_type_id         smallint     NOT NULL REFERENCES fuel_types(id)         ON DELETE RESTRICT,
    brand_id             integer      NOT NULL REFERENCES vehicle_brands(id)     ON DELETE RESTRICT,
    model_id             integer      REFERENCES vehicle_models(id)              ON DELETE RESTRICT,
    model_other          varchar(80),
    manufacture_year     smallint     NOT NULL CHECK (manufacture_year BETWEEN 1950 AND 2100),
    registration_number  varchar(20),
    transmission         varchar(12)  CHECK (transmission IN ('MANUAL','AUTOMATIC','OTHER')),
    nickname             varchar(40),
    notes                varchar(500),
    created_at           timestamptz  NOT NULL DEFAULT now(),
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    deleted_at           timestamptz,
    CONSTRAINT ck_vehicles_model CHECK (model_id IS NOT NULL OR model_other IS NOT NULL)
);
CREATE INDEX ix_vehicles_owner_active ON vehicles (owner_user_id) WHERE deleted_at IS NULL;

-- ---------------------------------------------------------------------
-- 4. Providers (module: provider)
-- ---------------------------------------------------------------------
CREATE TABLE providers (
    id                   uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_user_id        uuid          NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    business_name        varchar(150)  NOT NULL,
    provider_type        varchar(20)   NOT NULL CHECK (provider_type IN
                           ('GARAGE','MOBILE_MECHANIC','TOWING','BATTERY','TYRE','OTHER')),
    description          varchar(1000),
    phone                varchar(20),             -- NULL only when CLOSED (account deleted)
    address_line         varchar(200),            -- NULL only when CLOSED
    city                 varchar(80)   NOT NULL,
    district             varchar(80)   NOT NULL,
    country_code         char(2)       NOT NULL DEFAULT 'LK',
    location             geography(Point, 4326) NOT NULL,
    service_radius_km    numeric(5,1)  NOT NULL CHECK (service_radius_km > 0 AND service_radius_km <= 100),
    offers_roadside      boolean       NOT NULL DEFAULT false,
    accepting_requests   boolean       NOT NULL DEFAULT false,
    verification_status  varchar(12)   NOT NULL DEFAULT 'DRAFT' CHECK (verification_status IN
                           ('DRAFT','PENDING','APPROVED','REJECTED','SUSPENDED','CLOSED')),
    -- DB-A: concurrent-job capacity. active_jobs is maintained ONLY by trigger trg_requests_active_jobs
    max_concurrent_jobs  smallint      NOT NULL DEFAULT 1 CHECK (max_concurrent_jobs BETWEEN 1 AND 20),
    active_jobs          smallint      NOT NULL DEFAULT 0,
    rejection_reason     varchar(500),
    submitted_at         timestamptz,
    verified_at          timestamptz,
    verified_by          uuid          REFERENCES users(id) ON DELETE RESTRICT,
    time_zone            varchar(40)   NOT NULL DEFAULT 'Asia/Colombo',
    rating_avg           numeric(3,2)  NOT NULL DEFAULT 0 CHECK (rating_avg BETWEEN 0 AND 5),
    rating_count         integer       NOT NULL DEFAULT 0 CHECK (rating_count >= 0),
    offers_accepted      integer       NOT NULL DEFAULT 0 CHECK (offers_accepted >= 0),
    offers_rejected      integer       NOT NULL DEFAULT 0 CHECK (offers_rejected >= 0),
    offers_timed_out     integer       NOT NULL DEFAULT 0 CHECK (offers_timed_out >= 0),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ux_providers_owner UNIQUE (owner_user_id),
    -- DB-A: the database itself refuses more accepted active jobs than the capacity, even under races
    CONSTRAINT ck_providers_capacity CHECK (active_jobs >= 0 AND active_jobs <= max_concurrent_jobs),
    CONSTRAINT ck_providers_contact  CHECK (verification_status = 'CLOSED' OR (phone IS NOT NULL AND address_line IS NOT NULL)),
    CONSTRAINT ck_providers_rejected_reason CHECK (verification_status <> 'REJECTED' OR rejection_reason IS NOT NULL)
);
-- Spatial index only on searchable providers (smaller and faster)
CREATE INDEX ix_providers_location_approved ON providers USING gist (location)
    WHERE verification_status = 'APPROVED';
CREATE INDEX ix_providers_verification_queue ON providers (submitted_at)
    WHERE verification_status = 'PENDING';

CREATE TABLE provider_services (
    provider_id  uuid     NOT NULL REFERENCES providers(id) ON DELETE CASCADE,
    service_id   smallint NOT NULL REFERENCES services(id)  ON DELETE RESTRICT,
    created_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider_id, service_id)
);
CREATE INDEX ix_provider_services_service ON provider_services (service_id, provider_id);

CREATE TABLE provider_vehicle_compatibility (
    id            bigint   GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider_id   uuid     NOT NULL REFERENCES providers(id)          ON DELETE CASCADE,
    category_id   smallint NOT NULL REFERENCES vehicle_categories(id) ON DELETE RESTRICT,
    fuel_type_id  smallint REFERENCES fuel_types(id)                  ON DELETE RESTRICT, -- NULL = all fuel types
    CONSTRAINT ux_provider_compat UNIQUE NULLS NOT DISTINCT (provider_id, category_id, fuel_type_id)
);
CREATE INDEX ix_provider_compat_lookup ON provider_vehicle_compatibility (category_id, fuel_type_id, provider_id);

CREATE TABLE provider_operating_hours (
    id           bigint   GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider_id  uuid     NOT NULL REFERENCES providers(id) ON DELETE CASCADE,
    day_of_week  smallint NOT NULL CHECK (day_of_week BETWEEN 1 AND 7), -- 1 = Monday (ISO)
    open_24h     boolean  NOT NULL DEFAULT false,
    opens_at     time,
    closes_at    time,  -- closes_at < opens_at means "closes after midnight"
    CONSTRAINT ux_provider_hours_day UNIQUE (provider_id, day_of_week),
    CONSTRAINT ck_provider_hours CHECK (
        (open_24h AND opens_at IS NULL AND closes_at IS NULL)
     OR (NOT open_24h AND opens_at IS NOT NULL AND closes_at IS NOT NULL AND opens_at <> closes_at))
);

CREATE TABLE provider_verification_documents (
    id                 uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_id        uuid         NOT NULL REFERENCES providers(id) ON DELETE CASCADE,
    doc_type           varchar(30)  NOT NULL CHECK (doc_type IN ('BUSINESS_REGISTRATION','NIC','OTHER')), -- v1.4: was 20, too short for BUSINESS_REGISTRATION (21); fixed by Flyway V3
    storage_key        varchar(200) NOT NULL UNIQUE,
    original_filename  varchar(200) NOT NULL,
    content_type       varchar(40)  NOT NULL CHECK (content_type IN ('application/pdf','image/jpeg','image/png')),
    size_bytes         integer      NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 5242880),
    status             varchar(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACCEPTED','REJECTED')),
    reviewed_by        uuid         REFERENCES users(id) ON DELETE RESTRICT,
    reviewed_at        timestamptz,
    rejection_reason   varchar(500),
    uploaded_at        timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_provider_documents_provider ON provider_verification_documents (provider_id);

-- ---------------------------------------------------------------------
-- 5. Assistance (module: assistance)
-- ---------------------------------------------------------------------
CREATE TABLE assistance_requests (
    id                       uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_user_id         uuid         NOT NULL REFERENCES users(id)         ON DELETE RESTRICT,
    vehicle_id               uuid         NOT NULL REFERENCES vehicles(id)      ON DELETE RESTRICT,
    vehicle_snapshot         jsonb        NOT NULL,
    problem_type_id          smallint     NOT NULL REFERENCES problem_types(id) ON DELETE RESTRICT,
    service_id               smallint     NOT NULL REFERENCES services(id)      ON DELETE RESTRICT,
    description              varchar(500),
    location                 geography(Point, 4326) NOT NULL,
    location_accuracy_m      integer      CHECK (location_accuracy_m >= 0),
    location_note            varchar(200),
    selected_provider_id     uuid         NOT NULL REFERENCES providers(id)     ON DELETE RESTRICT,
    assigned_provider_id     uuid         REFERENCES providers(id)              ON DELETE RESTRICT,
    auto_fallback            boolean      NOT NULL DEFAULT true,
    status                   varchar(12)  NOT NULL DEFAULT 'PENDING' CHECK (status IN
                               ('PENDING','ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS',
                                'COMPLETED','REJECTED','EXPIRED','CANCELLED')),
    close_reason             varchar(30)  CHECK (close_reason IN
                               ('NO_ELIGIBLE_PROVIDER','MAX_ATTEMPTS','REQUEST_EXPIRED',
                                'CANCELLED_BY_CUSTOMER','CANCELLED_BY_PROVIDER','COMPLETED',
                                'CANCELLED_BY_ADMIN',      -- SM-1: unaccepted request of a suspended customer
                                'REASSIGNED_BY_ADMIN',     -- SM-1: accepted job moved to a replacement request
                                'CLOSED_BY_SUPPORT')),     -- SM-1/SM-3: ongoing job ended by a support decision
    cancel_reason            varchar(300),
    -- configuration snapshot taken at creation (BR-03): later config changes
    -- never alter requests already in progress
    attempt_timeout_seconds  integer      NOT NULL CHECK (attempt_timeout_seconds BETWEEN 30 AND 900),
    max_attempts             smallint     NOT NULL CHECK (max_attempts BETWEEN 1 AND 20),
    attempt_count            smallint     NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    expires_at               timestamptz  NOT NULL,
    idempotency_key          uuid         NOT NULL,
    -- SM-1: a replacement request points to the one it replaces (one replacement at most)
    replaces_request_id      uuid         REFERENCES assistance_requests(id) ON DELETE RESTRICT,
    -- SM-1: support intervention for jobs that must not be cancelled automatically
    intervention_status      varchar(10)  NOT NULL DEFAULT 'NONE' CHECK (intervention_status IN ('NONE','OPEN','RESOLVED')),
    intervention_reason      varchar(30)  CHECK (intervention_reason IN ('PROVIDER_SUSPENDED','CUSTOMER_SUSPENDED')),
    intervention_opened_at   timestamptz,
    intervention_resolved_at timestamptz,
    accepted_at              timestamptz,
    closed_at                timestamptz,
    version                  integer      NOT NULL DEFAULT 0,
    created_at               timestamptz  NOT NULL DEFAULT now(),
    updated_at               timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ux_requests_idempotency UNIQUE (customer_user_id, idempotency_key),
    CONSTRAINT ux_requests_replaces    UNIQUE (replaces_request_id),
    CONSTRAINT ck_requests_intervention CHECK (
        (intervention_status = 'NONE'     AND intervention_reason IS NULL AND intervention_opened_at IS NULL AND intervention_resolved_at IS NULL)
     OR (intervention_status = 'OPEN'     AND intervention_reason IS NOT NULL AND intervention_opened_at IS NOT NULL AND intervention_resolved_at IS NULL)
     OR (intervention_status = 'RESOLVED' AND intervention_reason IS NOT NULL AND intervention_opened_at IS NOT NULL AND intervention_resolved_at IS NOT NULL)),
    CONSTRAINT ck_requests_expiry CHECK (expires_at > created_at),
    CONSTRAINT ck_requests_attempts CHECK (attempt_count <= max_attempts),
    -- an accepted-or-later request always has exactly one assigned provider; a pending one never has
    CONSTRAINT ck_requests_assignment CHECK (
        (status = 'PENDING' AND assigned_provider_id IS NULL)
     OR (status IN ('ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS','COMPLETED') AND assigned_provider_id IS NOT NULL)
     OR (status IN ('REJECTED','EXPIRED','CANCELLED'))),
    -- closed_at is set exactly when the request reaches a final state
    CONSTRAINT ck_requests_closed CHECK (
        (status IN ('COMPLETED','REJECTED','EXPIRED','CANCELLED')) = (closed_at IS NOT NULL)),
    CONSTRAINT ck_requests_cancel_reason CHECK (
        close_reason IS DISTINCT FROM 'CANCELLED_BY_PROVIDER' OR cancel_reason IS NOT NULL)
);
-- BR-09: at most ONE active request per customer, enforced by the database
CREATE UNIQUE INDEX ux_requests_one_active_per_customer ON assistance_requests (customer_user_id)
    WHERE status IN ('PENDING','ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS');
CREATE INDEX ix_requests_expiry_sweep  ON assistance_requests (expires_at) WHERE status = 'PENDING';
CREATE INDEX ix_requests_customer      ON assistance_requests (customer_user_id, created_at DESC);
CREATE INDEX ix_requests_provider_jobs ON assistance_requests (assigned_provider_id, status);
CREATE INDEX ix_requests_open_interventions ON assistance_requests (intervention_opened_at) WHERE intervention_status = 'OPEN';

CREATE TABLE assistance_request_attempts (
    id             uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id     uuid         NOT NULL REFERENCES assistance_requests(id) ON DELETE RESTRICT,
    provider_id    uuid         NOT NULL REFERENCES providers(id)           ON DELETE RESTRICT,
    attempt_no     smallint     NOT NULL CHECK (attempt_no >= 1),
    status         varchar(10)  NOT NULL DEFAULT 'OFFERED' CHECK (status IN
                     ('OFFERED','ACCEPTED','REJECTED','TIMED_OUT','WITHDRAWN')),
    selection      varchar(20)  NOT NULL CHECK (selection IN ('CUSTOMER_SELECTED','AUTO_NEXT')),
    distance_km    numeric(6,2) NOT NULL CHECK (distance_km >= 0),
    rank_score     numeric(5,4),
    offered_at     timestamptz  NOT NULL DEFAULT now(),
    expires_at     timestamptz  NOT NULL,
    responded_at   timestamptz,
    reject_reason  varchar(300),
    withdraw_reason varchar(30) CHECK (withdraw_reason IN
                     ('REQUEST_CANCELLED','REQUEST_EXPIRED','PROVIDER_SUSPENDED','PROVIDER_AT_CAPACITY')),
    CONSTRAINT ck_attempts_deadline CHECK (expires_at > offered_at),
    CONSTRAINT ck_attempts_open     CHECK ((status = 'OFFERED') = (responded_at IS NULL)),
    CONSTRAINT ck_attempts_withdraw CHECK ((status = 'WITHDRAWN') = (withdraw_reason IS NOT NULL)),
    CONSTRAINT ux_attempts_number   UNIQUE (request_id, attempt_no),
    CONSTRAINT ux_attempts_provider UNIQUE (request_id, provider_id)   -- BR-07: never offer the same provider twice
);
-- BR-07: at most ONE open offer per request at any time
CREATE UNIQUE INDEX ux_attempts_one_open_offer ON assistance_request_attempts (request_id) WHERE status = 'OFFERED';
-- no conflicting assignment: at most ONE accepted attempt per request
CREATE UNIQUE INDEX ux_attempts_one_accepted   ON assistance_request_attempts (request_id) WHERE status = 'ACCEPTED';
CREATE INDEX ix_attempts_timeout_sweep ON assistance_request_attempts (expires_at) WHERE status = 'OFFERED';
CREATE INDEX ix_attempts_provider_open ON assistance_request_attempts (provider_id) WHERE status = 'OFFERED';
CREATE INDEX ix_attempts_provider_hist ON assistance_request_attempts (provider_id, offered_at DESC);

CREATE TABLE request_status_history (
    id             bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    request_id     uuid         NOT NULL REFERENCES assistance_requests(id) ON DELETE RESTRICT,
    from_status    varchar(12),
    to_status      varchar(12)  NOT NULL,
    actor_type     varchar(10)  NOT NULL CHECK (actor_type IN ('CUSTOMER','PROVIDER','SYSTEM','ADMIN')),
    actor_user_id  uuid         REFERENCES users(id) ON DELETE RESTRICT,
    reason_code    varchar(40),   -- a code only (e.g. CUSTOMER_CANCELLED, OFFER_TIMED_OUT); never free text, so history holds no personal data
    created_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_history_actor CHECK ((actor_type = 'SYSTEM') = (actor_user_id IS NULL))
);
CREATE INDEX ix_history_request ON request_status_history (request_id, created_at);

-- ---------------------------------------------------------------------
-- 6. Reviews (module: review)
-- ---------------------------------------------------------------------
CREATE TABLE reviews (
    id                uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id        uuid         NOT NULL REFERENCES assistance_requests(id) ON DELETE RESTRICT,
    provider_id       uuid         NOT NULL REFERENCES providers(id)           ON DELETE RESTRICT,
    customer_user_id  uuid         NOT NULL REFERENCES users(id)               ON DELETE RESTRICT,
    rating            smallint     NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment           varchar(1000),
    status            varchar(8)   NOT NULL DEFAULT 'VISIBLE' CHECK (status IN ('VISIBLE','HIDDEN')),
    hidden_by         uuid         REFERENCES users(id) ON DELETE RESTRICT,
    hidden_reason     varchar(300),
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ux_reviews_request UNIQUE (request_id),   -- BR-11: one review per request
    CONSTRAINT ck_reviews_hidden CHECK ((status = 'HIDDEN') = (hidden_by IS NOT NULL))
);
CREATE INDEX ix_reviews_provider_visible ON reviews (provider_id, created_at DESC) WHERE status = 'VISIBLE';

-- ---------------------------------------------------------------------
-- 7. Notifications & outbox (module: notification)
-- ---------------------------------------------------------------------
CREATE TABLE device_tokens (
    id            uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       uuid          NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    fcm_token     varchar(4096) NOT NULL,
    platform      varchar(10)   NOT NULL DEFAULT 'ANDROID' CHECK (platform IN ('ANDROID','IOS')),
    created_at    timestamptz   NOT NULL DEFAULT now(),
    last_seen_at  timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ux_device_tokens_token UNIQUE (fcm_token)
);
CREATE INDEX ix_device_tokens_user ON device_tokens (user_id);

CREATE TABLE notifications (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        varchar(40)  NOT NULL,
    title       varchar(120) NOT NULL,
    body        varchar(300) NOT NULL,
    data        jsonb        NOT NULL DEFAULT '{}'::jsonb,
    read_at     timestamptz,
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user   ON notifications (user_id, created_at DESC);
CREATE INDEX ix_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;

CREATE TABLE outbox_messages (
    id                 uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    channel            varchar(8)   NOT NULL CHECK (channel IN ('PUSH','EMAIL')),
    type               varchar(40)  NOT NULL,
    recipient_user_id  uuid         REFERENCES users(id) ON DELETE CASCADE,
    notification_id    uuid         REFERENCES notifications(id) ON DELETE SET NULL,
    payload            jsonb        NOT NULL,
    status             varchar(8)   NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED','EXPIRED')),
    attempts           smallint     NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at    timestamptz  NOT NULL DEFAULT now(),
    expires_at         timestamptz,  -- do not send after this time (e.g. password-reset link lifetime)
    last_error         varchar(500),
    created_at         timestamptz  NOT NULL DEFAULT now(),
    sent_at            timestamptz,
    CONSTRAINT ck_outbox_sent CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
);
CREATE INDEX ix_outbox_due ON outbox_messages (next_attempt_at) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------
-- 8. Administration & audit (module: admin)
-- ---------------------------------------------------------------------
CREATE TABLE admin_audit_log (
    id             bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_user_id  uuid         NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    action         varchar(50)  NOT NULL,
    target_type    varchar(30)  NOT NULL,
    target_id      varchar(64)  NOT NULL,
    reason         varchar(500),
    details        jsonb        NOT NULL DEFAULT '{}'::jsonb,
    created_at     timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_target  ON admin_audit_log (target_type, target_id, created_at DESC);
CREATE INDEX ix_audit_created ON admin_audit_log (created_at DESC);

-- ---------------------------------------------------------------------
-- 8b. Public contact lists (module: catalog) - UI-5, UI-7
-- ---------------------------------------------------------------------
CREATE TABLE emergency_contacts (
    id                smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    country_code      char(2)      NOT NULL,
    service_code      varchar(30)  NOT NULL CHECK (service_code ~ '^[A-Z][A-Z_]{1,29}$'),
    name              varchar(80)  NOT NULL CHECK (length(trim(name)) > 0),
    phone             varchar(15)  NOT NULL CHECK (phone ~ '^[0-9]{3,15}$'),   -- short codes like 119 or full numbers, digits only
    description       varchar(300) NOT NULL CHECK (length(trim(description)) > 0),
    source            varchar(300) NOT NULL CHECK (length(trim(source)) > 0), -- where the number was verified
    last_verified_on  date         NOT NULL,
    sort_order        smallint     NOT NULL DEFAULT 0,
    active            boolean      NOT NULL DEFAULT true,
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    updated_by        uuid         REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT ux_emergency_contacts UNIQUE (country_code, service_code)
);

CREATE TABLE support_contacts (
    id            smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    country_code  char(2)      NOT NULL,
    channel       varchar(10)  NOT NULL CHECK (channel IN ('PHONE','WHATSAPP','EMAIL')),
    value         varchar(254) NOT NULL,
    label         varchar(80),
    sort_order    smallint     NOT NULL DEFAULT 0,
    active        boolean      NOT NULL DEFAULT true,
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    uuid         REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT ux_support_contacts UNIQUE (country_code, channel, value),
    CONSTRAINT ck_support_value CHECK (
        (channel IN ('PHONE','WHATSAPP') AND value ~ '^\+[1-9][0-9]{7,14}$')
     OR (channel = 'EMAIL' AND value ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'))
);
-- No support contacts are seeded: the real phone/WhatsApp numbers are provided by the owner before launch (UI-5).

-- UI-7: a country that has emergency contacts can never be left with none.
-- Checked at COMMIT (deferred), so an admin can replace the whole list in one transaction.
CREATE FUNCTION check_emergency_contacts_not_empty() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM emergency_contacts WHERE country_code = OLD.country_code AND active) THEN
        RAISE EXCEPTION 'EMERGENCY_CONTACTS_EMPTY: country % would have no active emergency contacts', OLD.country_code
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER trg_emergency_contacts_not_empty
    AFTER UPDATE OR DELETE ON emergency_contacts
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_emergency_contacts_not_empty();

-- Initial Sri Lanka list (verified 2026-12-09 from public sources; MUST be re-verified against
-- official sources before launch, M12). Seeded by the catalogue migration, not by application code.
INSERT INTO emergency_contacts (country_code, service_code, name, phone, description, source, last_verified_on, sort_order) VALUES
 ('LK','POLICE',    'Police emergency', '119',  'Police emergency service, 24 hours',                       'Sri Lanka Police; TRCSL numbering list',  DATE '2026-12-09', 1),
 ('LK','AMBULANCE', 'Ambulance (Suwa Seriya)', '1990', 'Free pre-hospital emergency ambulance service, 24 hours', 'Ministry of Health 1990 service; TRCSL numbering list', DATE '2026-12-09', 2),
 ('LK','FIRE',      'Fire and rescue',  '110',  'Fire and rescue service, 24 hours',                        'Sri Lanka Police public notice, 18 Dec 2025', DATE '2026-12-09', 3);

-- =====================================================================
-- 9. Integrity triggers (DB-A capacity, DB-D derived statistics, DB-E protection)
-- =====================================================================

-- 9.1 DB-A: keep providers.active_jobs in step with accepted active requests.
-- Runs inside the same transaction as the status change: if the transaction
-- rolls back, the count rolls back too (no double counting on retries).
CREATE FUNCTION trg_requests_active_jobs() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    old_active boolean := false;
    new_active boolean := false;
BEGIN
    IF TG_OP IN ('UPDATE','DELETE') THEN
        old_active := OLD.status IN ('ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS') AND OLD.assigned_provider_id IS NOT NULL;
    END IF;
    IF TG_OP IN ('INSERT','UPDATE') THEN
        new_active := NEW.status IN ('ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS') AND NEW.assigned_provider_id IS NOT NULL;
    END IF;
    IF old_active AND (NOT new_active OR OLD.assigned_provider_id IS DISTINCT FROM NEW.assigned_provider_id) THEN
        UPDATE providers SET active_jobs = active_jobs - 1 WHERE id = OLD.assigned_provider_id;
    END IF;
    IF new_active AND (NOT old_active OR OLD.assigned_provider_id IS DISTINCT FROM NEW.assigned_provider_id) THEN
        -- ck_providers_capacity rejects this if the provider is already full.
        -- SM-1: only an APPROVED provider can gain a job. The UPDATE waits for any concurrent
        -- suspension of the same provider and then re-checks the status, so the race is safe.
        UPDATE providers SET active_jobs = active_jobs + 1
         WHERE id = NEW.assigned_provider_id AND verification_status = 'APPROVED';
        IF NOT FOUND THEN
            RAISE EXCEPTION 'PROVIDER_NOT_ACTIVE: provider % is not APPROVED', NEW.assigned_provider_id
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER trg_requests_active_jobs
    AFTER INSERT OR UPDATE OF status, assigned_provider_id OR DELETE ON assistance_requests
    FOR EACH ROW EXECUTE FUNCTION trg_requests_active_jobs();

-- 9.2 DB-D: offer counters (accepted / rejected / timed out) follow the attempts table.
CREATE FUNCTION trg_attempts_counters() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP IN ('UPDATE','DELETE') AND OLD.status IN ('ACCEPTED','REJECTED','TIMED_OUT') THEN
        UPDATE providers SET
            offers_accepted  = offers_accepted  - (OLD.status = 'ACCEPTED')::int,
            offers_rejected  = offers_rejected  - (OLD.status = 'REJECTED')::int,
            offers_timed_out = offers_timed_out - (OLD.status = 'TIMED_OUT')::int
        WHERE id = OLD.provider_id;
    END IF;
    IF TG_OP IN ('INSERT','UPDATE') AND NEW.status IN ('ACCEPTED','REJECTED','TIMED_OUT') THEN
        UPDATE providers SET
            offers_accepted  = offers_accepted  + (NEW.status = 'ACCEPTED')::int,
            offers_rejected  = offers_rejected  + (NEW.status = 'REJECTED')::int,
            offers_timed_out = offers_timed_out + (NEW.status = 'TIMED_OUT')::int
        WHERE id = NEW.provider_id;
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER trg_attempts_counters
    AFTER INSERT OR UPDATE OF status OR DELETE ON assistance_request_attempts
    FOR EACH ROW EXECUTE FUNCTION trg_attempts_counters();

-- 9.3 DB-D: rating average and count are recomputed from the VISIBLE reviews
-- (exact recount, so they can never drift).
CREATE FUNCTION trg_reviews_rating() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE pid uuid := COALESCE(NEW.provider_id, OLD.provider_id);
BEGIN
    UPDATE providers p SET
        rating_count = s.cnt,
        rating_avg   = COALESCE(s.avg, 0)
    FROM (SELECT count(*)::int AS cnt, round(avg(rating)::numeric, 2) AS avg
            FROM reviews WHERE provider_id = pid AND status = 'VISIBLE') s
    WHERE p.id = pid;
    RETURN NULL;
END $$;
CREATE TRIGGER trg_reviews_rating
    AFTER INSERT OR UPDATE OF status, rating OR DELETE ON reviews
    FOR EACH ROW EXECUTE FUNCTION trg_reviews_rating();

-- 9.4 DB-D: reconciliation - compares cached values with the source records.
-- Any row returned is a mismatch. Checked nightly by ReconciliationJob.
CREATE VIEW v_provider_stats_mismatch AS
SELECT p.id AS provider_id,
       p.active_jobs,       a.active_jobs      AS actual_active_jobs,
       p.offers_accepted,   o.accepted         AS actual_offers_accepted,
       p.offers_rejected,   o.rejected         AS actual_offers_rejected,
       p.offers_timed_out,  o.timed_out        AS actual_offers_timed_out,
       p.rating_count,      r.cnt              AS actual_rating_count,
       p.rating_avg,        r.avg              AS actual_rating_avg
FROM providers p
LEFT JOIN LATERAL (SELECT count(*)::int AS active_jobs FROM assistance_requests
                   WHERE assigned_provider_id = p.id
                     AND status IN ('ACCEPTED','ON_THE_WAY','ARRIVED','IN_PROGRESS')) a ON true
LEFT JOIN LATERAL (SELECT count(*) FILTER (WHERE status = 'ACCEPTED')::int  AS accepted,
                          count(*) FILTER (WHERE status = 'REJECTED')::int  AS rejected,
                          count(*) FILTER (WHERE status = 'TIMED_OUT')::int AS timed_out
                   FROM assistance_request_attempts WHERE provider_id = p.id) o ON true
LEFT JOIN LATERAL (SELECT count(*)::int AS cnt, COALESCE(round(avg(rating)::numeric, 2), 0) AS avg
                   FROM reviews WHERE provider_id = p.id AND status = 'VISIBLE') r ON true
WHERE p.active_jobs      <> a.active_jobs
   OR p.offers_accepted  <> o.accepted
   OR p.offers_rejected  <> o.rejected
   OR p.offers_timed_out <> o.timed_out
   OR p.rating_count     <> r.cnt
   OR p.rating_avg       <> r.avg;

-- 9.5 DB-E: protected records. Rows can never be EDITED; they can be DELETED
-- only by the retention job once older than the retention period (provisional:
-- 3 years, to be confirmed in the M11 legal review; changed by a new migration).
CREATE FUNCTION forbid_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Table % is protected: UPDATE is not allowed', TG_TABLE_NAME;
END $$;
CREATE FUNCTION allow_delete_after_retention() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.created_at > now() - interval '3 years' THEN
        RAISE EXCEPTION 'Table % is protected: rows younger than the retention period cannot be deleted', TG_TABLE_NAME;
    END IF;
    RETURN OLD;
END $$;
CREATE TRIGGER trg_history_no_update BEFORE UPDATE ON request_status_history
    FOR EACH ROW EXECUTE FUNCTION forbid_update();
CREATE TRIGGER trg_history_retention BEFORE DELETE ON request_status_history
    FOR EACH ROW EXECUTE FUNCTION allow_delete_after_retention();
CREATE TRIGGER trg_audit_no_update BEFORE UPDATE ON admin_audit_log
    FOR EACH ROW EXECUTE FUNCTION forbid_update();
CREATE TRIGGER trg_audit_retention BEFORE DELETE ON admin_audit_log
    FOR EACH ROW EXECUTE FUNCTION allow_delete_after_retention();
