package com.autorescue.db.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;

/**
 * M1 database test 37 and the spatial-index check (docs/03-database.md section 7): the
 * documented discovery query, run on the Colombo sample data.
 * Customer at Colombo Fort, hybrid car, tyre repair, 15 km search radius.
 */
@DisplayName("Database rules: nearby search with PostGIS (M1 test 37 and spatial index)")
class NearbySearchRulesTest extends IsolatedDatabaseTest {

	private static final double FORT_LON = 79.8500;

	private static final double FORT_LAT = 6.9344;

	private static final int SEARCH_RADIUS_M = 15_000;

	/** The discovery query of section 7, unchanged: :point is written out as in section 7 (longitude first). */
	private static final String DISCOVERY_QUERY = """
			SELECT p.id, p.business_name, p.phone, p.rating_avg, p.rating_count,
			       p.offers_accepted, p.offers_rejected, p.offers_timed_out,
			       ST_Distance(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) AS distance_m
			FROM providers p
			WHERE p.verification_status = 'APPROVED'
			  AND ST_DWithin(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
			  AND ST_DWithin(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, p.service_radius_km * 1000)
			  AND EXISTS (SELECT 1 FROM provider_services ps
			              WHERE ps.provider_id = p.id AND ps.service_id = ?)
			  AND EXISTS (SELECT 1 FROM provider_vehicle_compatibility c
			              WHERE c.provider_id = p.id AND c.category_id = ?
			                AND (c.fuel_type_id IS NULL OR c.fuel_type_id = ?))
			ORDER BY distance_m
			LIMIT 50""";

	@Test
	@DisplayName("DB-37 Colombo Fort, hybrid car, tyre repair, 15 km: Borella 3.7 km, Nugegoda 8.8 km, Kandy excluded")
	void db37_documentedSearchFindsTheExpectedProviders() throws SQLException {
		this.data.runScript("/db/fixtures/colombo-sample.sql");

		assertThat(search("")).isEqualTo(List.of("Kamal Tyre Centre 3.7 km", "Sunil Auto Care 8.8 km"));
		// Kandy Motors is excluded only because it is too far away (its own radius is 100 km).
		assertThat(this.data.text("""
				SELECT round((ST_Distance(location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) / 1000)::numeric)
				FROM providers WHERE business_name = 'Kandy Motors'""", FORT_LON, FORT_LAT)).isEqualTo("95");
	}

	@Test
	@DisplayName("DB-SPATIAL The nearby search uses the spatial index ix_providers_location_approved")
	void dbSpatial_searchUsesTheSpatialIndex() throws SQLException {
		this.data.runScript("/db/fixtures/colombo-sample.sql");
		// 3,000 more approved providers spread over the north of Sri Lanka, far from Colombo, so the
		// table is large enough for PostgreSQL's planner to prefer the index (as in production).
		this.data.execute("""
				INSERT INTO users (role, full_name, email, phone, password_hash, age_confirmed, terms_version,
				                   terms_accepted_at)
				SELECT 'PROVIDER', 'Filler ' || n, 'filler' || n || '@colombo-sample.invalid', '+94000000000',
				       'not-a-real-hash', true, '1.0', now()
				FROM generate_series(1, 3000) AS n""");
		this.data.execute("""
				INSERT INTO providers (owner_user_id, business_name, provider_type, phone, address_line, city, district,
				                       location, service_radius_km, verification_status)
				SELECT u.id, 'Filler garage', 'GARAGE', '+94000000000', 'Test address', 'Jaffna', 'Jaffna',
				       ST_SetSRID(ST_MakePoint(80.0 + (n % 60) * 0.01, 8.0 + (n / 60) * 0.03), 4326)::geography,
				       10, 'APPROVED'
				FROM generate_series(1, 3000) AS n
				JOIN users u ON u.email = 'filler' || n || '@colombo-sample.invalid'""");
		this.data.execute("ANALYZE");

		String plan = String.join("\n", search("EXPLAIN "));

		assertThat(plan).contains("ix_providers_location_approved");
		// The answer is unchanged by the extra providers.
		assertThat(search("")).isEqualTo(List.of("Kamal Tyre Centre 3.7 km", "Sunil Auto Care 8.8 km"));
	}

	/** The id of a catalogue row from the sample data (the query takes ids, as in the application). */
	private int id(String table, String code) throws SQLException {
		return (int) this.data.number("SELECT id FROM " + table + " WHERE code = ?", code);
	}

	/** Runs the discovery query (or "EXPLAIN " + query) and returns "name distance" lines (or plan lines). */
	private List<String> search(String prefix) throws SQLException {
		List<String> lines = new ArrayList<>();
		try (PreparedStatement statement = this.db.prepareStatement(prefix + DISCOVERY_QUERY)) {
			Object[] parameters = { FORT_LON, FORT_LAT, FORT_LON, FORT_LAT, SEARCH_RADIUS_M, FORT_LON, FORT_LAT,
					id("services", "TYRE_REPAIR"), id("vehicle_categories", "CAR"),
					id("fuel_types", "HYBRID") };
			for (int i = 0; i < parameters.length; i++) {
				statement.setObject(i + 1, parameters[i]);
			}
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					lines.add(prefix.isEmpty()
							? rows.getString("business_name") + " " + String.format(Locale.ROOT, "%.1f", rows.getDouble("distance_m") / 1000) + " km"
							: rows.getString(1));
				}
			}
		}
		return lines;
	}

}
