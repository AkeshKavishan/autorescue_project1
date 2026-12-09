package com.autorescue.db.support;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.Rule.UNIQUE;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Proves the test machinery itself can be trusted:
 * - Refusals does NOT pass when the wrong rule refuses, when the change is accepted, or when
 *   the test's own SQL is broken (so a rule test can only pass for the intended reason);
 * - every test really gets its own database built from all migrations, separate from all others.
 */
@DisplayName("Database test support: self-checks")
class DatabaseTestSupportSelfTest extends IsolatedDatabaseTest {

	@Test
	@DisplayName("A refusal by a DIFFERENT constraint makes the check fail")
	void refusalByADifferentConstraintIsReported() throws SQLException {
		this.data.userWithEmail("CUSTOMER", "same@test.autorescue.invalid");

		assertThatThrownBy(() -> assertRefusedBy(UNIQUE, "ux_providers_owner",
				() -> this.data.userWithEmail("CUSTOMER", "same@test.autorescue.invalid")))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("ux_users_email");
	}

	@Test
	@DisplayName("An ACCEPTED change, or a broken test SQL statement, makes the check fail")
	void acceptedChangeOrBrokenSqlIsReported() {
		assertThatThrownBy(() -> assertRefusedBy(UNIQUE, "ux_users_email", () -> this.data.customer()))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("ACCEPTED");

		// A typo in a table name is error 42P01, not a rule: it must never count as a refusal.
		assertThatThrownBy(() -> assertRefusedBy(CHECK, "ck_users_phone",
				() -> this.data.execute("INSERT INTO userz (id) VALUES (gen_random_uuid())")))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("42P01");
	}

	@Test
	@DisplayName("The race helper fails when the other session is NOT waiting for a lock")
	void raceHelperDetectsASessionThatIsNotBlocked() throws SQLException {
		Connection idle = openSession();
		int pid = Concurrency.backendPid(idle);

		assertThatThrownBy(() -> Concurrency.awaitWaitingForLock(this.db, pid, 1))
			.isInstanceOf(AssertionError.class)
			.hasMessageContaining("never waited for a lock");
	}

	@Test
	@DisplayName("Each test database is a fresh copy of all migrations (V1, V2, V3)")
	void eachTestDatabaseIsAFreshCopyOfTheMigrations() throws SQLException {
		assertThat(this.data.text("SELECT current_database()")).startsWith("t_").isNotEqualTo("autorescue");
		assertThat(this.data.text("""
				SELECT string_agg(version::text || ':' || success::text, ',' ORDER BY installed_rank)
				FROM flyway_schema_history""")).isEqualTo("1:true,2:true,3:true");
		assertThat(this.data.number("""
				SELECT count(*) FROM pg_tables
				WHERE schemaname = 'public' AND tablename NOT IN ('spatial_ref_sys', 'flyway_schema_history')"""))
			.isEqualTo(26);
		assertThat(this.data.number("SELECT count(*) FROM emergency_contacts")).isEqualTo(3);
		assertThat(this.data.number("SELECT count(*) FROM users")).isZero();
	}

	@Test
	@DisplayName("Data written in one test database is invisible in another")
	void testDatabasesAreIsolatedFromEachOther() throws SQLException {
		this.data.customer();
		TestDatabases.FreshDatabase other = TestDatabases.create();
		try (Connection otherConnection = other.connect()) {
			assertThat(other.name()).isNotEqualTo(this.database.name());
			assertThat(new TestData(otherConnection).number("SELECT count(*) FROM users")).isZero();
		}
		finally {
			TestDatabases.drop(other);
		}
		assertThat(this.data.number("SELECT count(*) FROM users")).isOne();
	}

}
