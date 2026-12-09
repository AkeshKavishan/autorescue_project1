package com.autorescue.db.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Hands out brand-new, private databases for database-rule tests (M2-DB-02).
 *
 * How it works:
 * 1. The first time it is used, ONE temporary PostGIS 17-3.5 container is started.
 * 2. Inside it, Flyway builds a database called "autorescue_template" from all real migrations.
 *    That database is then locked (no connections allowed) and marked as a template.
 * 3. Every test asks for its own copy: CREATE DATABASE t_&lt;random&gt; TEMPLATE autorescue_template.
 *    Copying takes a fraction of a second, so each test starts from exactly the migrated state,
 *    can commit freely, and can never see another test's data.
 * 4. After the test, its copy is dropped. The container is removed when the test run ends.
 *
 * The developer's local database (container "autorescue-db") is never used.
 */
public final class TestDatabases {

	private static final String TEMPLATE = "autorescue_template";

	/** PostgreSQL's port inside the container; Docker maps it to a free port on the PC. */
	private static final int POSTGRES_PORT = 5432;

	private static final PostgreSQLContainer SERVER = new PostgreSQLContainer(
			PostgisTestcontainersConfiguration.POSTGIS_IMAGE);

	private static boolean templateReady;

	private TestDatabases() {
	}

	/** One private database for one test. */
	public record FreshDatabase(String name, String jdbcUrl, String username, String password) {

		public Connection connect() throws SQLException {
			return DriverManager.getConnection(this.jdbcUrl, this.username, this.password);
		}

	}

	/**
	 * Creates a new database copied from the migrated template. "synchronized": if tests ever
	 * run in parallel, only one copy is made at a time (PostgreSQL requires that nobody uses the
	 * template while it is being copied), and every copy has a unique random name.
	 */
	public static synchronized FreshDatabase create() throws SQLException {
		if (!templateReady) {
			SERVER.start();
			buildTemplate();
			templateReady = true;
		}
		String name = "t_" + UUID.randomUUID().toString().replace("-", "");
		execute("CREATE DATABASE " + name + " TEMPLATE " + TEMPLATE);
		return new FreshDatabase(name, urlOf(name), SERVER.getUsername(), SERVER.getPassword());
	}

	/** Removes a test's database, closing any connection the test left open. */
	public static synchronized void drop(FreshDatabase database) throws SQLException {
		execute("DROP DATABASE IF EXISTS " + database.name() + " WITH (FORCE)");
	}

	private static void buildTemplate() throws SQLException {
		execute("CREATE DATABASE " + TEMPLATE);
		Flyway.configure()
			.dataSource(urlOf(TEMPLATE), SERVER.getUsername(), SERVER.getPassword())
			.load()
			.migrate();
		// No one may connect to the template from now on; a copy fails if anyone is connected.
		execute("ALTER DATABASE " + TEMPLATE + " WITH ALLOW_CONNECTIONS false IS_TEMPLATE true");
		execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '" + TEMPLATE + "'");
	}

	private static String urlOf(String database) {
		return "jdbc:postgresql://" + SERVER.getHost() + ":" + SERVER.getMappedPort(POSTGRES_PORT)
				+ "/" + database;
	}

	/** Runs an administrative command in the container's own default database. */
	private static void execute(String sql) throws SQLException {
		try (Connection admin = DriverManager.getConnection(urlOf(SERVER.getDatabaseName()), SERVER.getUsername(),
				SERVER.getPassword()); Statement statement = admin.createStatement()) {
			statement.execute(sql);
		}
	}

}
