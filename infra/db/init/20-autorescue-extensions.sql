-- AutoRescue: local development database initialisation.
-- Runs automatically ONCE, when the Docker data volume is first created.
-- The postgis/postgis image has already created the "postgis" extension by this point (10_postgis.sh).
--
-- Note: Flyway migration V1 (milestone M2) will also run "CREATE EXTENSION IF NOT EXISTS ..."
-- for every extension the schema needs, so production does not depend on this file.

-- Case-insensitive text: lets users.email be unique regardless of letter case.
CREATE EXTENSION IF NOT EXISTS citext;

-- Make sure PostGIS is present even if the image's own init script changes in future.
CREATE EXTENSION IF NOT EXISTS postgis;
