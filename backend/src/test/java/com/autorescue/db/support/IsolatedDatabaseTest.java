package com.autorescue.db.support;

import java.sql.Connection;
import java.sql.SQLException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/**
 * Base class for database-rule tests: before EACH test, a private copy of the migrated database
 * (all migrations) is created; after it, the copy is dropped. Tests cannot affect each other, even when
 * they commit, and the order in which they run does not matter.
 *
 * Plain JDBC, no Spring: these tests check the database itself, not application code.
 */
public abstract class IsolatedDatabaseTest {

	/** This test's own database. */
	protected TestDatabases.FreshDatabase database;

	/** A connection to it, in auto-commit mode: every statement is its own transaction. */
	protected Connection db;

	/** Helper that inserts valid rows. */
	protected TestData data;

	@BeforeEach
	void createPrivateDatabase() throws SQLException {
		this.database = TestDatabases.create();
		this.db = this.database.connect();
		this.data = new TestData(this.db);
	}

	@AfterEach
	void dropPrivateDatabase() throws SQLException {
		try {
			if (this.db != null) {
				this.db.close();
			}
		}
		finally {
			if (this.database != null) {
				TestDatabases.drop(this.database);
			}
		}
	}

}
