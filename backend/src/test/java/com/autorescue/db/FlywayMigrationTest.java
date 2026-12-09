package com.autorescue.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.sql.Connection;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Starts the application on a temporary PostGIS 17-3.5 database and checks what Flyway
 * built at startup (backlog M2-DB-01).
 */
@SpringBootTest
@Import(PostgisTestcontainersConfiguration.class)
class FlywayMigrationTest {

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private PostgreSQLContainer container;

	@Test
	void theApplicationUsesTheTemporaryDatabaseOnly() throws Exception {
		assertThat(this.container.isRunning()).isTrue();
		try (Connection connection = this.dataSource.getConnection()) {
			assertThat(connection.getMetaData().getURL())
				.contains(":" + this.container.getMappedPort(5432) + "/");
		}
		assertThat(this.jdbc.queryForObject("SELECT current_database()", String.class))
			.isEqualTo(this.container.getDatabaseName())
			.isNotEqualTo("autorescue");
	}

	@Test
	void migrationsV1ToV3WereAppliedSuccessfully() {
		MigrationInfo[] applied = this.flyway.info().applied();
		assertThat(applied).extracting((info) -> info.getVersion().getVersion(), MigrationInfo::getState)
			.containsExactly(tuple("1", MigrationState.SUCCESS), tuple("2", MigrationState.SUCCESS),
					tuple("3", MigrationState.SUCCESS));
	}

	@Test
	void v1CreatedTheApproved26Tables() {
		assertThat(this.jdbc.queryForList("""
				SELECT c.relname FROM pg_class c
				WHERE c.relkind = 'r' AND c.relnamespace = 'public'::regnamespace
				  AND c.relname <> 'flyway_schema_history'
				  AND NOT EXISTS (SELECT 1 FROM pg_depend d
				                  WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid AND d.deptype = 'e')
				""", String.class))
			.containsExactlyInAnyOrder("users", "refresh_tokens", "password_reset_tokens", "vehicle_categories",
					"fuel_types", "vehicle_brands", "vehicle_models", "services", "problem_types",
					"problem_type_services", "vehicles", "providers", "provider_services",
					"provider_vehicle_compatibility", "provider_operating_hours", "provider_verification_documents",
					"assistance_requests", "assistance_request_attempts", "request_status_history", "reviews",
					"device_tokens", "notifications", "outbox_messages", "admin_audit_log", "emergency_contacts",
					"support_contacts");
	}

	@Test
	void providersHaveTheSpatialIndexForNearbySearch() {
		assertThat(this.jdbc.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'ix_providers_location_approved'", String.class))
			.contains("USING gist (location)")
			.contains("'APPROVED'");
		assertThat(this.jdbc.queryForObject("""
				SELECT format_type(atttypid, atttypmod) FROM pg_attribute
				WHERE attrelid = 'providers'::regclass AND attname = 'location'
				""", String.class)).isEqualTo("geography(Point,4326)");
	}

	@Test
	void v2SeededExactlyTheThreeApprovedSriLankanEmergencyNumbers() {
		assertThat(this.jdbc.queryForList(
				"SELECT country_code || ' ' || service_code || ' ' || phone FROM emergency_contacts ORDER BY sort_order",
				String.class))
			.containsExactly("LK POLICE 119", "LK AMBULANCE 1990", "LK FIRE 110");
	}

	@Test
	void noSupportContactsAreSeeded() {
		assertThat(this.jdbc.queryForObject("SELECT count(*) FROM support_contacts", Integer.class)).isZero();
	}

}
