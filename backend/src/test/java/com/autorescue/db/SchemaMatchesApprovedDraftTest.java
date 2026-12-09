package com.autorescue.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Backlog M2-DB-01: "schema diff vs draft = 0".
 *
 * Two brand-new temporary PostGIS 17-3.5 databases are started:
 * A is built by Flyway (all migrations: V1, V2, V3), B by running the approved design file
 * docs/03-database-schema-draft.sql itself. Their complete structures (see SchemaSnapshot)
 * must be identical. A self-check proves the comparison does detect a difference.
 *
 * Plain JDBC, no Spring: nothing here can reach the developer's local database.
 */
class SchemaMatchesApprovedDraftTest {

	private static final Path APPROVED_DRAFT = Path.of("..", "docs", "03-database-schema-draft.sql");

	private static final PostgreSQLContainer migrated = new PostgreSQLContainer(
			PostgisTestcontainersConfiguration.POSTGIS_IMAGE);

	private static final PostgreSQLContainer fromDraft = new PostgreSQLContainer(
			PostgisTestcontainersConfiguration.POSTGIS_IMAGE);

	private static List<String> tablesBeforeMigration;

	@BeforeAll
	static void buildBothDatabases() throws Exception {
		migrated.start();
		fromDraft.start();
		try (Connection connection = connect(migrated)) {
			tablesBeforeMigration = onlyLinesStartingWith(SchemaSnapshot.take(connection), "table|");
		}
		Flyway.configure()
			.dataSource(migrated.getJdbcUrl(), migrated.getUsername(), migrated.getPassword())
			.load()
			.migrate();
		try (Connection connection = connect(fromDraft); Statement statement = connection.createStatement()) {
			statement.execute(Files.readString(APPROVED_DRAFT));
		}
	}

	@AfterAll
	static void stopBothDatabases() {
		migrated.stop();
		fromDraft.stop();
	}

	@Test
	void migrationsStartFromACompletelyEmptyDatabase() {
		// The image pre-installs PostGIS (its objects are ignored); there are no AutoRescue tables yet.
		assertThat(tablesBeforeMigration).isEmpty();
	}

	@Test
	void flywayBuiltDatabaseIsIdenticalToTheApprovedDraft() throws SQLException {
		List<String> fromFlyway = snapshot(migrated);
		List<String> approved = snapshot(fromDraft);

		// Guard: the snapshot really contains the structure (so "identical" cannot mean "both empty")
		assertThat(onlyLinesStartingWith(fromFlyway, "table|")).hasSize(26);
		assertThat(onlyLinesStartingWith(fromFlyway, "constraint|")).isNotEmpty();
		assertThat(onlyLinesStartingWith(fromFlyway, "trigger|")).isNotEmpty();

		assertThat(SchemaSnapshot.differences(approved, "approved draft", fromFlyway, "Flyway migrations"))
			.as("differences between the approved draft and the Flyway migrations")
			.isEmpty();
	}

	@Test
	void comparisonDetectsAPlantedDifference() throws SQLException {
		List<String> approved = snapshot(fromDraft);
		try (Connection connection = connect(migrated)) {
			connection.setAutoCommit(false);
			try (Statement statement = connection.createStatement()) {
				// PostgreSQL can undo structure changes, so these are rolled back afterwards
				statement.execute("ALTER TABLE users ADD COLUMN planted_difference integer");
				statement.execute("DROP INDEX ix_outbox_due");
			}
			List<String> changed = SchemaSnapshot.take(connection);
			connection.rollback();

			List<String> differences = SchemaSnapshot.differences(approved, "approved draft", changed, "changed");
			assertThat(differences).anyMatch((line) -> line.contains("planted_difference"))
				.anyMatch((line) -> line.contains("ix_outbox_due"));
		}
		// and after the rollback the databases are identical again
		assertThat(SchemaSnapshot.differences(approved, "approved draft", snapshot(migrated), "Flyway migrations"))
			.isEmpty();
	}

	private static List<String> snapshot(PostgreSQLContainer database) throws SQLException {
		try (Connection connection = connect(database)) {
			return SchemaSnapshot.take(connection);
		}
	}

	private static Connection connect(PostgreSQLContainer database) throws SQLException {
		return DriverManager.getConnection(database.getJdbcUrl(), database.getUsername(), database.getPassword());
	}

	private static List<String> onlyLinesStartingWith(List<String> lines, String prefix) {
		return lines.stream().filter((line) -> line.startsWith(prefix)).toList();
	}

}
