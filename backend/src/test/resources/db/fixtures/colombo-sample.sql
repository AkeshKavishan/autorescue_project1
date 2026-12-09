-- =====================================================================
-- TEST DATA ONLY (M2-DB-02): Colombo sample for the nearby-search tests (docs/03-database.md section 7).
-- Loaded into a test's temporary database; NEVER a migration (Flyway only reads db/migration).
-- Businesses are fictional; phone numbers are unassignable (+94 followed by zeros).
-- Locations are real approximate places: Colombo Fort (customer), Borella junction, Nugegoda, Kandy.
-- =====================================================================

INSERT INTO vehicle_categories (code, name) VALUES ('CAR', 'Car');
INSERT INTO fuel_types (code, name) VALUES ('PETROL', 'Petrol'), ('HYBRID', 'Hybrid');
INSERT INTO services (code, name, is_roadside) VALUES ('TYRE_REPAIR', 'Tyre repair', true),
                                                      ('BATTERY_JUMP', 'Battery jump-start', true);

INSERT INTO users (role, full_name, email, phone, password_hash, age_confirmed, terms_version, terms_accepted_at)
SELECT 'PROVIDER', 'Owner ' || n, 'owner' || n || '@colombo-sample.invalid', '+94000000000', 'not-a-real-hash',
       true, '1.0', now()
FROM generate_series(1, 7) AS n;

-- (owner number, name, status, longitude, latitude, own service radius in km)
INSERT INTO providers (owner_user_id, business_name, provider_type, phone, address_line, city, district,
                       location, service_radius_km, verification_status, accepting_requests)
SELECT u.id, p.name, 'GARAGE', '+94000000000', 'Test address', p.city, 'Colombo',
       ST_SetSRID(ST_MakePoint(p.lon, p.lat), 4326)::geography, p.radius_km, p.status, true
FROM (VALUES
    (1, 'Kamal Tyre Centre',          'Borella',    'APPROVED', 79.8775, 6.9147, 10.0),  -- expected: 3.7 km
    (2, 'Sunil Auto Care',            'Nugegoda',   'APPROVED', 79.8997, 6.8720, 15.0),  -- expected: 8.8 km
    (3, 'Kandy Motors',               'Kandy',      'APPROVED', 80.6350, 7.2906, 100.0), -- excluded: 95 km away
    (4, 'Pending Tyres',              'Borella',    'PENDING',  79.8780, 6.9150, 10.0),  -- excluded: not approved
    (5, 'Maradana Battery Point',     'Maradana',   'APPROVED', 79.8650, 6.9290, 10.0),  -- excluded: no tyre service
    (6, 'Dehiwala Small Radius Tyres','Dehiwala',   'APPROVED', 79.8650, 6.8510, 2.0),   -- excluded: own radius 2 km
    (7, 'Wellawatte Petrol Tyres',    'Wellawatte', 'APPROVED', 79.8580, 6.8770, 10.0)   -- excluded: petrol cars only
) AS p(n, name, city, status, lon, lat, radius_km)
JOIN users u ON u.email = 'owner' || p.n || '@colombo-sample.invalid';

INSERT INTO provider_services (provider_id, service_id)
SELECT p.id, s.id FROM providers p JOIN services s
  ON s.code = CASE WHEN p.business_name = 'Maradana Battery Point' THEN 'BATTERY_JUMP' ELSE 'TYRE_REPAIR' END;

-- Compatibility: cars of all fuel types (NULL), except Sunil (hybrid only) and Wellawatte (petrol only).
INSERT INTO provider_vehicle_compatibility (provider_id, category_id, fuel_type_id)
SELECT p.id, c.id, f.id
FROM providers p
CROSS JOIN vehicle_categories c
LEFT JOIN fuel_types f ON f.code = CASE p.business_name WHEN 'Sunil Auto Care' THEN 'HYBRID'
                                                        WHEN 'Wellawatte Petrol Tyres' THEN 'PETROL' END
WHERE c.code = 'CAR';
