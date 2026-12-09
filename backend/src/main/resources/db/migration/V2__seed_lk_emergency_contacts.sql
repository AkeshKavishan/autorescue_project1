-- =====================================================================
-- AutoRescue Flyway migration V2: Sri Lanka emergency numbers (M2-DB-01, UI-7)
-- Source: the INSERT in docs/03-database-schema-draft.sql v1.2, copied unchanged.
-- No support contacts are seeded (UI-5): the owner provides them before launch.
-- NEVER edit this file after it has been applied: corrections are new migrations.
-- =====================================================================

-- Initial Sri Lanka list (verified 2026-12-09 from public sources; MUST be re-verified against
-- official sources before launch, M12). Seeded by the catalogue migration, not by application code.
INSERT INTO emergency_contacts (country_code, service_code, name, phone, description, source, last_verified_on, sort_order) VALUES
 ('LK','POLICE',    'Police emergency', '119',  'Police emergency service, 24 hours',                       'Sri Lanka Police; TRCSL numbering list',  DATE '2026-12-09', 1),
 ('LK','AMBULANCE', 'Ambulance (Suwa Seriya)', '1990', 'Free pre-hospital emergency ambulance service, 24 hours', 'Ministry of Health 1990 service; TRCSL numbering list', DATE '2026-12-09', 2),
 ('LK','FIRE',      'Fire and rescue',  '110',  'Fire and rescue service, 24 hours',                        'Sri Lanka Police public notice, 18 Dec 2025', DATE '2026-12-09', 3);
